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
import com.dayseye.server.page.service.PageAccess;
import com.dayseye.server.production.domain.MetadataVersion;
import com.dayseye.server.production.dto.MetadataBlock;
import com.dayseye.server.production.dto.MetadataDocument;
import com.dayseye.server.production.dto.MetadataLatest;
import com.dayseye.server.production.dto.MetadataResponse;
import com.dayseye.server.production.dto.MetadataStatus;
import com.dayseye.server.production.repository.MetadataVersionRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.dto.ProjectJob;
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
 * 본문은 S3 projects/{projectId}/metadata/v{version}.json (MetadataDocument 모양, 워커도 같은 모양으로 쓴다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MetadataService {

    private final PageAccess access;
    private final MetadataVersionRepository metadataVersionRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final StorageService storage;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * 조회: 주인·관장·관리자. 최신 버전이 있으면 READY, 없으면 최근 METADATA 작업으로
     * PROCESSING(대기·진행 중)·FAILED, 작업도 없으면 NOT_STARTED.
     */
    @Transactional(readOnly = true)
    public MetadataResponse get(AuthUser user, long projectId) {
        Project project = access.findProjectForViewer(user, projectId);
        return metadataVersionRepository.findFirstByProjectIdOrderByVersionDesc(project.getId())
                .map(this::ready)
                .orElseGet(() -> notReady(project.getId()));
    }

    /**
     * 수정: 주인만, METADATA_REVIEW에서만. baseVersion이 최신이 아니면 409 VERSION_CONFLICT + 최신 버전 정보.
     * 기준 버전과 달라진 블록(새 블록 포함)은 editedByHuman=true, 그대로인 블록은 기준 버전의 값을 유지한다 (요청 값은 무시).
     */
    @Transactional
    public MetadataResponse update(AuthUser user, long projectId, int baseVersion, MetadataDocument document) {
        Project project = access.lockProjectForOwner(user, projectId);
        if (project.getStatus() != ProjectStatus.METADATA_REVIEW) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        requireUniqueBlockIds(document);
        MetadataVersion latest = metadataVersionRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.METADATA_NOT_READY));
        if (latest.getVersion() != baseVersion) {
            throw ConflictWithLatestException.of(ErrorCode.VERSION_CONFLICT, "baseVersion",
                    "최신 버전은 " + latest.getVersion() + "입니다",
                    new MetadataLatest(latest.getVersion(), latest.getSource(), UtcTime.toSeoul(latest.getCreatedAt())));
        }

        MetadataDocument marked = markEdited(read(latest), document);
        int version = latest.getVersion() + 1;
        String key = "projects/" + projectId + "/metadata/v" + version + ".json";
        deleteOnRollback(key);
        storage.put(key, jsonMapper.writeValueAsBytes(marked), "application/json");
        MetadataVersion saved = metadataVersionRepository.save(
                MetadataVersion.human(projectId, version, baseVersion, key, user.userId(), UtcTime.now(clock)));
        log.info("메타데이터 수정 projectId={} 버전 {} → {}", projectId, baseVersion, version);
        return response(saved, marked);
    }

    private MetadataResponse ready(MetadataVersion metadata) {
        return response(metadata, read(metadata));
    }

    private MetadataResponse response(MetadataVersion metadata, MetadataDocument document) {
        UserRef createdBy = metadata.getCreatedBy() == null ? null : userRepository.findById(metadata.getCreatedBy())
                .map(u -> new UserRef(u.getId(), u.getName())).orElse(null);
        return new MetadataResponse(MetadataStatus.READY, metadata.getVersion(), metadata.getSource(), createdBy,
                UtcTime.toSeoul(metadata.getCreatedAt()), document, document.needsCheckCount(), null);
    }

    private MetadataResponse notReady(long projectId) {
        return jobRepository.findLatestBookJob(projectId)
                .filter(job -> job.type() == JobType.METADATA)
                .map(job -> switch (job.status()) {
                    case PENDING, RUNNING -> MetadataResponse.notReady(MetadataStatus.PROCESSING,
                            new ProjectJob(job.type(), job.status(), null));
                    case FAILED -> MetadataResponse.notReady(MetadataStatus.FAILED,
                            new ProjectJob(job.type(), JobStatus.FAILED, job.lastError()));
                    default -> MetadataResponse.notReady(MetadataStatus.NOT_STARTED, null);
                })
                .orElseGet(() -> MetadataResponse.notReady(MetadataStatus.NOT_STARTED, null));
    }

    private MetadataDocument read(MetadataVersion metadata) {
        return jsonMapper.readValue(storage.get(metadata.getS3Key()), MetadataDocument.class);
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

    private static void requireUniqueBlockIds(MetadataDocument document) {
        Set<String> ids = new HashSet<>();
        for (MetadataBlock block : document.blocks()) {
            if (!ids.add(block.id())) {
                throw BusinessException.withField(ErrorCode.INVALID_INPUT, "document.blocks", "블록 id가 겹칩니다: " + block.id());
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
