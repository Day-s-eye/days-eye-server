package com.dayseye.server.page.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 페이지·검수 API의 공통 확인: 대상 찾기, 권한, 잠금.
 * - 보기(목록·상세·이력): 주인, 관장, 관리자 / 바꾸기(업로드·재촬영·판정·정정): 주인만 (역할은 컨트롤러 @PreAuthorize)
 * - 삭제된 프로젝트와 그 아래 페이지는 없는 것으로 (404)
 * - 바꾸는 API의 잠금 순서: projects → pages → jobs (CLAUDE.md 확정된 구현 결정)
 */
@Component
@RequiredArgsConstructor
public class PageAccess {

    private final ProjectRepository projectRepository;
    private final PageRepository pageRepository;

    /** 바꾸기 전: 프로젝트 행을 잠그고 주인인지 확인 */
    public Project lockProjectForOwner(AuthUser user, long projectId) {
        Project project = projectRepository.findActiveForUpdate(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROJECT_NOT_FOUND));
        if (!project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return project;
    }

    /** 바꾸기 전: 페이지의 프로젝트 행 → 페이지 행 순서로 잠그고 주인인지 확인 */
    public LockedPage lockPageForOwner(AuthUser user, long pageId) {
        long projectId = pageRepository.findProjectIdById(pageId).orElseThrow(PageAccess::pageNotFound);
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(PageAccess::pageNotFound);
        if (!project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Page page = pageRepository.findByIdForUpdate(pageId).orElseThrow(PageAccess::pageNotFound);
        return new LockedPage(project, page);
    }

    /** 촬영·검수 단계(CAPTURING)에서만 할 수 있는 작업. 검증 완료 뒤에는 409 INVALID_STATE */
    public void requireCapturing(Project project) {
        if (project.getStatus() != ProjectStatus.CAPTURING) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
    }

    /** 보기: 프로젝트를 찾고 볼 수 있는지 확인 */
    public Project findProjectForViewer(AuthUser user, long projectId) {
        Project project = projectRepository.findActive(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROJECT_NOT_FOUND));
        checkViewer(user, project);
        return project;
    }

    /** 보기: 페이지를 찾고 볼 수 있는지 확인 */
    public Page findPageForViewer(AuthUser user, long pageId) {
        Page page = pageRepository.findById(pageId).orElseThrow(PageAccess::pageNotFound);
        Project project = projectRepository.findActive(page.getProjectId()).orElseThrow(PageAccess::pageNotFound);
        checkViewer(user, project);
        return page;
    }

    private static void checkViewer(AuthUser user, Project project) {
        boolean canView = user.hasRole(UserRole.FINAL_REVIEWER) || user.hasRole(UserRole.ADMIN)
                || project.isOwnedBy(user.userId());
        if (!canView) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private static BusinessException pageNotFound() {
        return new BusinessException(ErrorCode.PAGE_NOT_FOUND);
    }

    /** 잠근 프로젝트와 페이지 */
    public record LockedPage(Project project, Page page) {
    }
}
