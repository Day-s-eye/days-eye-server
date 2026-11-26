package com.dayseye.server.job.service;

import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.service.JobRecoveryService.FailedJob;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.repository.UserRepository;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작업 실패(JOB_FAILED) 메일: 프로젝트 주인과 승인된 관리자 전원에게 (2026-11-18 결정). 탈퇴한 사람은 빼고.
 * 페이지가 많이 실패해도 메일이 쏟아지지 않도록 스케줄러 한 번에 책당 1통으로 묶는다.
 * 교열 실패는 OCR 결과로 넘기고 계속 진행하므로 보내지 않는다.
 */
@Service
@RequiredArgsConstructor
public class JobFailureNotifier {

    private static final String PREFIX = "[Day's eye] ";

    private final ProjectRepository projectRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Transactional
    public int notify(long bookId, List<FailedJob> failures) {
        List<FailedJob> mailable = failures.stream().filter(f -> f.type() != JobType.PROOFREAD).toList();
        Book book = bookRepository.findActive(bookId).orElse(null);
        if (mailable.isEmpty() || book == null) {
            return 0;
        }
        Project project = projectRepository.findById(book.getProjectId()).orElseThrow();
        Map<Long, User> recipients = new LinkedHashMap<>();
        userRepository.findById(project.getOwnerId()).filter(owner -> !owner.isWithdrawn())
                .ifPresent(owner -> recipients.put(owner.getId(), owner));
        userRepository.findAllByApprovalStatusAndRoleAndWithdrawnAtIsNull(ApprovalStatus.APPROVED, UserRole.ADMIN)
                .forEach(admin -> recipients.putIfAbsent(admin.getId(), admin));
        String body = body(project, book, mailable);
        for (User user : recipients.values()) {
            notificationService.send(NotificationType.JOB_FAILED, user.getId(), bookId,
                    new MailMessage(user.getEmail(), PREFIX + "작업 실패: " + book.getTitle(), body));
        }
        return recipients.size();
    }

    private static String body(Project project, Book book, List<FailedJob> failures) {
        Map<JobType, List<FailedJob>> byType = failures.stream()
                .collect(Collectors.groupingBy(FailedJob::type, () -> new EnumMap<>(JobType.class), Collectors.toList()));
        StringBuilder lines = new StringBuilder();
        byType.forEach((type, list) -> {
            String seqs = list.stream().map(FailedJob::seq).filter(Objects::nonNull).map(String::valueOf)
                    .collect(Collectors.joining(", "));
            lines.append("- ").append(typeName(type)).append(" ").append(list.size()).append("건");
            if (!seqs.isEmpty()) {
                lines.append(" (순번 ").append(seqs).append(")");
            }
            lines.append("\n  사유: ").append(list.getLast().lastError().isBlank() ? "알 수 없음" : list.getLast().lastError())
                    .append("\n");
        });
        return """
                '%s' 프로젝트의 '%s' 책 작업이 여러 번 다시 시도했지만 실패했습니다.

                %s
                관리자가 관리자 화면의 작업 목록에서 다시 처리할 수 있습니다.
                변환(HWP) 실패는 제작 담당자가 검수 화면에서 다시 변환을 요청하면 됩니다.
                """.formatted(project.getName(), book.getTitle(), lines);
    }

    private static String typeName(JobType type) {
        return switch (type) {
            case OCR -> "글자 인식(OCR)";
            case PROOFREAD -> "교열";
            case METADATA -> "메타데이터 생성";
            case HWP_EXPORT -> "HWP 변환";
        };
    }
}
