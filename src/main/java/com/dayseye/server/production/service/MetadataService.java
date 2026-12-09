package com.dayseye.server.production.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ConflictWithLatestException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.production.domain.MetadataVersion;
import com.dayseye.server.production.dto.MetadataBlock;
import com.dayseye.server.production.dto.MetadataCheck;
import com.dayseye.server.production.dto.MetadataDocument;
import com.dayseye.server.production.dto.MetadataLatest;
import com.dayseye.server.production.dto.MetadataResponse;
import com.dayseye.server.production.dto.MetadataStatus;
import com.dayseye.server.production.dto.StoredMetadata;
import com.dayseye.server.production.repository.MetadataVersionRepository;
import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.book.dto.BookJob;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * DAISY 구조(메타데이터): 조회(없으면 처리 상태), 수정(HUMAN 새 버전).
 * 본문은 S3 books/{bookId}/metadata/v{version}.json (MetadataDocument 모양 + 워커가 남긴 checks, StoredMetadata).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MetadataService {

    private final BookAccess access;
    private final MetadataVersionRepository metadataVersionRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final PageRepository pageRepository;
    private final StructureReviewService structureReviews;
    private final StorageService storage;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * 조회: 주인·관리자. 최신 버전이 있으면 READY, 없으면 최근 METADATA 작업으로
     * PROCESSING(대기·진행 중)·FAILED, 작업도 없으면 NOT_STARTED.
     */
    @Transactional(readOnly = true)
    public MetadataResponse get(AuthUser user, long bookId) {
        Book book = access.findForViewer(user, bookId).book();
        return metadataVersionRepository.findFirstByBookIdOrderByVersionDesc(book.getId())
                .map(this::ready)
                .orElseGet(() -> notReady(book.getId()));
    }

    /**
     * 수정: 주인만, METADATA_REVIEW에서만. baseVersion이 최신이 아니면 409 VERSION_CONFLICT + 최신 버전 정보.
     * 기준 버전과 달라진 블록(새 블록 포함)은 editedByHuman=true, 그대로인 블록은 기준 버전의 값을 유지한다 (요청 값은 무시).
     * 워커가 남긴 checks는 이어 간다 (블록을 가리키는 것은 그 블록이 남아 있을 때만). 블록이 실제로 바뀐 쪽은 구조 확인을 푼다.
     */
    @Transactional
    public MetadataResponse update(AuthUser user, long bookId, int baseVersion, MetadataDocument document) {
        Book book = access.lockForOwner(user, bookId).book();
        BookAccess.requireStatus(book, BookStatus.METADATA_REVIEW);
        requireValidBlocks(document);
        MetadataVersion latest = metadataVersionRepository.findFirstByBookIdOrderByVersionDesc(bookId)
                .orElseThrow(() -> new BusinessException(ErrorCode.METADATA_NOT_READY));
        if (latest.getVersion() != baseVersion) {
            throw ConflictWithLatestException.of(ErrorCode.VERSION_CONFLICT, "baseVersion",
                    "최신 버전은 " + latest.getVersion() + "입니다",
                    new MetadataLatest(latest.getVersion(), latest.getSource(), UtcTime.toSeoul(latest.getCreatedAt())));
        }

        StoredMetadata base = read(latest);
        MetadataDocument marked = markEdited(base.document(), document);
        StoredMetadata stored = new StoredMetadata(marked.biblio(), marked.blocks(), keepChecks(base.checks(), marked));
        int version = latest.getVersion() + 1;
        String key = "books/" + bookId + "/metadata/v" + version + ".json";
        deleteOnRollback(key);
        storage.put(key, jsonMapper.writeValueAsBytes(stored), "application/json");
        structureReviews.clearChangedPages(bookId, base.blocks(), marked.blocks());
        MetadataVersion saved = metadataVersionRepository.save(
                MetadataVersion.human(bookId, version, baseVersion, key, user.userId(), UtcTime.now(clock)));
        log.info("메타데이터 수정 bookId={} 버전 {} → {}", bookId, baseVersion, version);
        return response(saved, stored);
    }

    private MetadataResponse ready(MetadataVersion metadata) {
        return response(metadata, read(metadata));
    }

    private MetadataResponse response(MetadataVersion metadata, StoredMetadata stored) {
        UserRef createdBy = metadata.getCreatedBy() == null ? null : userRepository.findById(metadata.getCreatedBy())
                .map(u -> new UserRef(u.getId(), u.getName())).orElse(null);
        MetadataDocument document = stored.document();
        return new MetadataResponse(MetadataStatus.READY, metadata.getVersion(), metadata.getSource(), createdBy,
                UtcTime.toSeoul(metadata.getCreatedAt()), document, document.needsCheckCount(),
                withSeqs(metadata.getBookId(), stored.checks()), null);
    }

    /** checks의 seq를 지금 페이지 순번으로 채운다 (pageId가 없는 책 전체 항목은 그대로) */
    private List<MetadataCheck> withSeqs(long bookId, List<MetadataCheck> checks) {
        if (checks.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> seqs = pageRepository.findByBookIdOrderBySeqAsc(bookId).stream()
                .collect(Collectors.toMap(Page::getId, Page::getSeq));
        return checks.stream().map(c -> c.pageId() == null ? c : c.withSeq(seqs.getOrDefault(c.pageId(), c.seq()))).toList();
    }

    /** 사람이 저장한 새 버전에 이어 갈 checks: 블록을 가리키지 않는 것과, 가리키는 블록이 남아 있는 것 */
    static List<MetadataCheck> keepChecks(List<MetadataCheck> checks, MetadataDocument edited) {
        Set<String> ids = edited.blocks().stream().map(MetadataBlock::id).collect(Collectors.toSet());
        return checks.stream().filter(c -> c.blockId() == null || ids.contains(c.blockId())).toList();
    }

    private MetadataResponse notReady(long bookId) {
        return jobRepository.findLatestBookJob(bookId)
                .filter(job -> job.type() == JobType.METADATA)
                .map(job -> switch (job.status()) {
                    case PENDING, RUNNING -> MetadataResponse.notReady(MetadataStatus.PROCESSING,
                            new BookJob(job.type(), job.status(), null));
                    case FAILED -> MetadataResponse.notReady(MetadataStatus.FAILED,
                            new BookJob(job.type(), JobStatus.FAILED, job.lastError()));
                    default -> MetadataResponse.notReady(MetadataStatus.NOT_STARTED, null);
                })
                .orElseGet(() -> MetadataResponse.notReady(MetadataStatus.NOT_STARTED, null));
    }

    private StoredMetadata read(MetadataVersion metadata) {
        return jsonMapper.readValue(storage.get(metadata.getS3Key()), StoredMetadata.class);
    }

    static MetadataDocument markEdited(MetadataDocument base, MetadataDocument edited) {
        Map<String, MetadataBlock> baseBlocks = base.blocks().stream()
                .collect(Collectors.toMap(MetadataBlock::id, Function.identity(), (a, b) -> a));
        List<MetadataBlock> blocks = edited.blocks().stream().map(block -> {
            MetadataBlock before = baseBlocks.get(block.id());
            boolean unchanged = before != null && before.sameContent(block);
            return block.withEdited(unchanged ? before.editedByHuman() : true);
        }).toList();
        return new MetadataDocument(edited.biblio(), blocks);
    }

    /** 블록 id가 겹치지 않고, 종류에 맞지 않는 필드(listType·table)가 없어야 한다 */
    private static void requireValidBlocks(MetadataDocument document) {
        Set<String> ids = new HashSet<>();
        List<MetadataBlock> blocks = document.blocks();
        for (int i = 0; i < blocks.size(); i++) {
            MetadataBlock block = blocks.get(i);
            if (!ids.add(block.id())) {
                throw BusinessException.withField(ErrorCode.INVALID_INPUT, "document.blocks", "블록 id가 겹칩니다: " + block.id());
            }
            String problem = block.fieldProblem();
            if (problem != null) {
                throw BusinessException.withField(ErrorCode.INVALID_INPUT, "document.blocks[" + i + "]", problem);
            }
        }
    }

    private void deleteOnRollback(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("저장하지 못한 메타데이터 파일을 지우지 못했습니다 key={}", key, e);
                    }
                }
            }
        });
    }
}
