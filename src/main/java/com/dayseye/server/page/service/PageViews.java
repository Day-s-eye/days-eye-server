package com.dayseye.server.page.service;

import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.repository.JobRepository.JobSummary;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageImage;
import com.dayseye.server.page.domain.PageText;
import com.dayseye.server.page.domain.TextKind;
import com.dayseye.server.page.dto.PageDetail;
import com.dayseye.server.page.dto.PageImageInfo;
import com.dayseye.server.page.dto.PageJob;
import com.dayseye.server.page.dto.PageSummary;
import com.dayseye.server.page.dto.TextMark;
import com.dayseye.server.page.dto.TextVersion;
import com.dayseye.server.page.dto.WordConfidence;
import com.dayseye.server.page.repository.PageImageRepository;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.page.repository.PageTextRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 페이지·텍스트 응답 만들기. 사진은 5분짜리 presigned URL로, 텍스트 본문(md)은 S3에서 읽어 JSON에 그대로 담는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PageViews {

    /** processing으로 보여 줄 작업 상태 (DONE·CANCELED면 null) */
    private static final Set<JobStatus> VISIBLE_JOB_STATUSES = EnumSet.of(JobStatus.PENDING, JobStatus.RUNNING, JobStatus.FAILED);

    private final PageRepository pageRepository;
    private final PageImageRepository pageImageRepository;
    private final PageTextRepository pageTextRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final StorageService storage;
    private final JsonMapper jsonMapper;

    public PageSummary summary(Page page, PageImage image, PageJob processing) {
        return new PageSummary(page.getId(), page.getSeq(), page.getStatus(), page.getReviewResult(), page.getDetectedPageNo(),
                page.isProofSkipped(), image.getVersion(), image.getCaptureMode(), image.getClientRef(),
                storage.presignGet(image.getThumbKey()).url(),
                processing, UtcTime.toSeoul(page.getUpdatedAt()));
    }

    /** 페이지 하나 (현재 사진과 처리 중 작업을 읽어서) */
    public PageSummary summary(Page page) {
        PageImage image = pageImageRepository.findById(page.getCurrentImageId()).orElseThrow();
        return summary(page, image, processing(page));
    }

    /** 여러 페이지 (현재 사진과 작업을 한 번에 읽는다) */
    public List<PageSummary> summaries(long bookId, List<Page> pages) {
        if (pages.isEmpty()) {
            return List.of();
        }
        Map<Long, PageImage> images = pageImageRepository.findAllById(pages.stream().map(Page::getCurrentImageId).toList())
                .stream().collect(Collectors.toMap(PageImage::getId, Function.identity()));
        Map<Long, JobSummary> jobs = jobRepository.findLatestPageJobs(bookId);
        return pages.stream()
                .map(p -> summary(p, images.get(p.getCurrentImageId()), toPageJob(jobs.get(p.getId()))))
                .toList();
    }

    public PageDetail detail(Page page) {
        long imageId = page.getCurrentImageId();
        PageImage image = pageImageRepository.findById(imageId).orElseThrow();
        PageText ocr = pageTextRepository.findFirstByPageIdAndImageIdAndKindOrderByVersionDesc(page.getId(), imageId, TextKind.OCR)
                .orElse(null);
        PageText proof = pageTextRepository.findFirstByPageIdAndImageIdAndKindOrderByVersionDesc(page.getId(), imageId, TextKind.PROOF)
                .orElse(null);
        PageText latest = pageTextRepository.findFirstByPageIdAndImageIdOrderByVersionDesc(page.getId(), imageId).orElse(null);

        Set<Long> userIds = new HashSet<>();
        userIds.add(image.getUploadedBy());
        if (page.getReviewedBy() != null) {
            userIds.add(page.getReviewedBy());
        }
        if (latest != null && latest.getCreatedBy() != null) {
            userIds.add(latest.getCreatedBy());
        }
        Map<Long, UserRef> users = userRefs(userIds);
        Map<Long, Integer> imageVersions = Map.of(image.getId(), image.getVersion());

        PageImageInfo imageInfo = new PageImageInfo(image.getVersion(), storage.presignGet(image.getImageKey()).url(),
                storage.presignGet(image.getThumbKey()).url(), image.getCaptureMode(), users.get(image.getUploadedBy()),
                UtcTime.toSeoul(image.getCreatedAt()), image.getClientRef());
        Long prev = pageRepository.findFirstByBookIdAndSeqLessThanOrderBySeqDesc(page.getBookId(), page.getSeq())
                .map(Page::getId).orElse(null);
        Long next = pageRepository.findFirstByBookIdAndSeqGreaterThanOrderBySeqAsc(page.getBookId(), page.getSeq())
                .map(Page::getId).orElse(null);
        TextVersion ocrText = text(ocr, imageVersions, users);
        TextVersion proofText = text(proof, imageVersions, users);
        // 교열 뒤 사람이 고치지 않았으면 최신 = 교열 결과라 S3를 다시 읽지 않는다
        TextVersion latestText = latest != null && proof != null && latest.getId().equals(proof.getId())
                ? proofText : text(latest, imageVersions, users);
        return new PageDetail(page.getId(), page.getBookId(), page.getSeq(), page.getStatus(), page.getReviewResult(),
                page.getReviewedBy() == null ? null : users.get(page.getReviewedBy()), UtcTime.toSeoul(page.getReviewedAt()),
                page.getDetectedPageNo(), page.isProofSkipped(), imageInfo,
                ocrText, proofText, latestText,
                processing(page), prev, next, wordConfidences(page, ocr, ocrText, latestText), UtcTime.toSeoul(page.getUpdatedAt()));
    }

    /**
     * 낱말 신뢰도: 현재 사진의 OCR 메타(S3 json의 words: [[낱말, 신뢰도], ...])를 읽어 latestText 위치로 옮긴다.
     * 메타가 없거나 읽지 못해도 페이지 상세는 그대로 준다 (빈 목록)
     */
    private List<WordConfidence> wordConfidences(Page page, PageText ocr, TextVersion ocrText, TextVersion latestText) {
        if (ocr == null || ocr.getMetaKey() == null || latestText == null) {
            return List.of();
        }
        try {
            List<WordAlignment.Word> words = ocrWords(jsonMapper.readTree(storage.get(ocr.getMetaKey())));
            return WordAlignment.align(ocrText.content(), words, latestText.content());
        } catch (RuntimeException e) {
            log.warn("낱말 신뢰도를 읽지 못함 pageId={} metaKey={}: {}", page.getId(), ocr.getMetaKey(), e.toString());
            return List.of();
        }
    }

    /** 워커가 남긴 형식에서 [낱말(문자열), 신뢰도(숫자)]인 것만 */
    static List<WordAlignment.Word> ocrWords(JsonNode meta) {
        JsonNode words = meta == null ? null : meta.get("words");
        if (words == null || !words.isArray()) {
            return List.of();
        }
        List<WordAlignment.Word> result = new ArrayList<>();
        for (JsonNode w : words) {
            if (w.isArray() && w.size() >= 2 && w.get(0).isString() && w.get(1).isNumber()) {
                double confidence = w.get(1).doubleValue();
                if (confidence >= 0 && confidence <= 1) {
                    result.add(new WordAlignment.Word(w.get(0).asString(), confidence));
                }
            }
        }
        return result;
    }

    /** 텍스트 한 버전 */
    public TextVersion text(PageText text) {
        return texts(List.of(text)).getFirst();
    }

    /** 텍스트 여러 버전 (사진 버전과 고친 사람을 한 번에 읽는다) */
    public List<TextVersion> texts(List<PageText> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> imageVersions = pageImageRepository.findAllById(
                        texts.stream().map(PageText::getImageId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(PageImage::getId, PageImage::getVersion));
        Map<Long, UserRef> users = userRefs(texts.stream().map(PageText::getCreatedBy).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return texts.stream().map(t -> text(t, imageVersions, users)).toList();
    }

    /** 현재 사진에 대한 가장 최근 OCR·교열 작업이 대기·진행 중·실패면 그 작업, 아니면 null */
    public PageJob processing(Page page) {
        return toPageJob(jobRepository.findLatestPageJob(page.getId(), page.getCurrentImageId()).orElse(null));
    }

    private TextVersion text(PageText text, Map<Long, Integer> imageVersions, Map<Long, UserRef> users) {
        if (text == null) {
            return null;
        }
        String content = storage.getText(text.getMdKey());
        return new TextVersion(text.getVersion(), text.getKind(), content,
                text.getConfidence() == null ? null : text.getConfidence().doubleValue(),
                imageVersions.getOrDefault(text.getImageId(), 0),
                text.getCreatedBy() == null ? null : users.get(text.getCreatedBy()),
                UtcTime.toSeoul(text.getCreatedAt()), marks(text, content));
    }

    /**
     * 교열 결과(PROOF)의 확인할 자리: 메타(S3 json의 marks: [{pos, len, kind, suggestion, char}])를 읽어 UTF-16 위치로 바꾼다.
     * 메타가 없거나 읽지 못해도 텍스트는 그대로 준다 (빈 목록)
     */
    private List<TextMark> marks(PageText text, String content) {
        if (text.getKind() != TextKind.PROOF || text.getMetaKey() == null) {
            return List.of();
        }
        try {
            return proofMarks(jsonMapper.readTree(storage.get(text.getMetaKey())), content);
        } catch (RuntimeException e) {
            log.warn("교열 표시를 읽지 못함 pageId={} metaKey={}: {}", text.getPageId(), text.getMetaKey(), e.toString());
            return List.of();
        }
    }

    /** 워커의 marks (pos·len은 코드포인트) → content 안의 UTF-16 위치. 범위를 벗어난 것은 뺀다 */
    static List<TextMark> proofMarks(JsonNode meta, String content) {
        JsonNode marks = meta == null ? null : meta.get("marks");
        if (marks == null || !marks.isArray() || content == null) {
            return List.of();
        }
        int codePoints = content.codePointCount(0, content.length());
        List<TextMark> result = new ArrayList<>();
        for (JsonNode m : marks) {
            JsonNode pos = m.get("pos");
            JsonNode len = m.get("len");
            if (pos == null || !pos.isIntegralNumber() || len == null || !len.isIntegralNumber()) {
                continue;
            }
            int from = pos.intValue();
            int count = len.intValue();
            if (from < 0 || count < 1 || from + count > codePoints) {
                continue;
            }
            int start = content.offsetByCodePoints(0, from);
            int end = content.offsetByCodePoints(start, count);
            result.add(new TextMark(start, end - start, textOf(m.get("kind")), blankToNull(textOf(m.get("suggestion"))),
                    content.substring(start, end)));
        }
        return result;
    }

    private static String textOf(JsonNode node) {
        return node == null || !node.isString() ? null : node.asString();
    }

    private static String blankToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static PageJob toPageJob(JobSummary job) {
        if (job == null || !VISIBLE_JOB_STATUSES.contains(job.status())) {
            return null;
        }
        return new PageJob(job.type(), job.status(), job.status() == JobStatus.FAILED ? job.lastError() : null);
    }

    private Map<Long, UserRef> userRefs(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName()), (a, b) -> a));
    }
}
