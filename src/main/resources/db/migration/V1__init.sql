-- Days eye 초기 스키마 (docs/erd/days_eye_erd.dbml 기준, 테이블 15개)
-- - enum은 VARCHAR(30) (값 목록은 dbml의 enum과 코드 enum)
-- - 시각(DATETIME)은 전부 UTC. API는 서울 시간으로 바꿔 응답
-- - updated_at은 ON UPDATE CURRENT_TIMESTAMP (서버·워커 어느 쪽이 바꿔도 자동 갱신)
-- - ERD Note의 추가 제약: page_images (id, page_id) 복합 외래키 3개, jobs.active_key 생성 컬럼 + UNIQUE,
--   jobs CHECK, metadata_versions (id, project_id) 복합 외래키
-- - 외래키에는 CASCADE·SET NULL을 쓰지 않는다 (MySQL: 생성 컬럼·CHECK에 쓰이는 컬럼의 외래키는 제한)

-- ───────── 회원 ─────────

CREATE TABLE users (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    name            VARCHAR(50)  NOT NULL,
    email           VARCHAR(255) NOT NULL COMMENT '소문자로 저장 (앞뒤 공백 제거)',
    org             VARCHAR(100) NULL     COMMENT '소속 기관',
    approval_status VARCHAR(30)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING|APPROVED|REJECTED',
    role            VARCHAR(30)  NULL     COMMENT 'PRODUCER|FINAL_REVIEWER|ADMIN. 미승인이면 null',
    processed_by    BIGINT       NULL     COMMENT '승인 또는 반려한 관리자',
    processed_at    DATETIME     NULL,
    reject_reason   VARCHAR(255) NULL,
    terms_agreed_at DATETIME     NOT NULL,
    last_login_at   DATETIME     NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email),
    KEY idx_users_approval_status (approval_status),
    CONSTRAINT fk_users_processed_by FOREIGN KEY (processed_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE local_credentials (
    user_id            BIGINT       NOT NULL COMMENT 'users.id와 1:1. 아이디로 가입한 사람만',
    login_id           VARCHAR(50)  NOT NULL,
    password_hash      VARCHAR(100) NOT NULL COMMENT 'BCrypt',
    failed_login_count INT          NOT NULL DEFAULT 0 COMMENT '로그인·비밀번호 변경 실패 시 +1, 5회면 10분 잠금',
    locked_until       DATETIME     NULL,
    created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_local_credentials_login_id (login_id),
    CONSTRAINT fk_local_credentials_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE social_accounts (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    user_id          BIGINT       NOT NULL,
    provider         VARCHAR(30)  NOT NULL COMMENT 'GOOGLE|APPLE',
    provider_subject VARCHAR(255) NOT NULL COMMENT 'ID 토큰의 sub',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_social_accounts_provider_subject (provider, provider_subject),
    KEY idx_social_accounts_user (user_id),
    CONSTRAINT fk_social_accounts_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE refresh_tokens (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    user_id    BIGINT   NOT NULL,
    token_hash CHAR(64) NOT NULL COMMENT 'SHA-256. 원문은 저장하지 않음',
    expires_at DATETIME NOT NULL COMMENT '발급 + 14일',
    revoked_at DATETIME NULL     COMMENT '로그아웃, 재발급(회전), 비밀번호 변경·재설정, 가입 반려 시 기록',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_tokens_token_hash (token_hash),
    KEY idx_refresh_tokens_user (user_id),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE email_codes (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    email         VARCHAR(255) NOT NULL,
    purpose       VARCHAR(30)  NOT NULL COMMENT 'FIND_ID|RESET_PW',
    code_hash     CHAR(64)     NOT NULL,
    attempt_count INT          NOT NULL DEFAULT 0 COMMENT '틀린 입력 횟수',
    expires_at    DATETIME     NOT NULL,
    used_at       DATETIME     NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_email_codes_email_purpose (email, purpose)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ───────── 프로젝트·페이지 ─────────

CREATE TABLE projects (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    owner_id          BIGINT       NOT NULL,
    name              VARCHAR(100) NOT NULL,
    book_title        VARCHAR(255) NOT NULL,
    author            VARCHAR(255) NULL,
    publisher         VARCHAR(255) NULL,
    isbn              VARCHAR(20)  NULL,
    cover_key         VARCHAR(512) NULL     COMMENT '표지 S3 키 projects/{id}/cover.{jpg|png}',
    status            VARCHAR(30)  NOT NULL DEFAULT 'CAPTURING'
                          COMMENT 'CAPTURING|METADATA_RUNNING|METADATA_REVIEW|CONVERTING|FINAL_REVIEW|COMPLETED',
    final_approved_by BIGINT       NULL,
    final_approved_at DATETIME     NULL,
    deleted_at        DATETIME     NULL     COMMENT '값이 있으면 삭제된 프로젝트 (모든 API에서 404)',
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_projects_owner_deleted (owner_id, deleted_at),
    KEY idx_projects_status (status),
    CONSTRAINT fk_projects_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_projects_final_approved_by FOREIGN KEY (final_approved_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- current_image_id의 복합 외래키는 page_images를 만든 뒤 아래에서 추가 (서로 참조)
CREATE TABLE pages (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    project_id       BIGINT      NOT NULL,
    seq              INT         NOT NULL COMMENT '촬영 순번. 재촬영해도 유지',
    current_image_id BIGINT      NULL     COMMENT '지금 쓰는 사진. 업로드 트랜잭션 안에서 바로 채움',
    status           VARCHAR(30) NOT NULL DEFAULT 'UPLOADED'
                         COMMENT 'UPLOADED|OCR_DONE|PROOF_DONE|VERIFIED|RETAKE_REQUESTED|CORRECTION_PENDING',
    review_result    VARCHAR(30) NULL     COMMENT 'O|X_PHOTO|X_TEXT. 재촬영 시 초기화',
    reviewed_by      BIGINT      NULL,
    reviewed_at      DATETIME    NULL,
    detected_page_no VARCHAR(20) NULL     COMMENT 'OCR이 찾은 쪽번호',
    proof_skipped    BOOLEAN     NOT NULL DEFAULT FALSE COMMENT '교열 반복 실패로 OCR 결과를 넘긴 경우',
    created_at       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pages_project_seq (project_id, seq),
    KEY idx_pages_project_status (project_id, status),
    CONSTRAINT fk_pages_project FOREIGN KEY (project_id) REFERENCES projects (id),
    CONSTRAINT fk_pages_reviewed_by FOREIGN KEY (reviewed_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE page_images (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    page_id      BIGINT       NOT NULL,
    version      INT          NOT NULL COMMENT '페이지 안에서 1부터, 재촬영마다 +1',
    image_key    VARCHAR(512) NOT NULL,
    thumb_key    VARCHAR(512) NOT NULL,
    capture_mode VARCHAR(30)  NOT NULL COMMENT 'SINGLE|DOUBLE',
    uploaded_by  BIGINT       NOT NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_page_images_page_version (page_id, version),
    -- 복합 외래키(같은 페이지의 사진만 연결)의 참조 대상
    UNIQUE KEY uk_page_images_id_page (id, page_id),
    CONSTRAINT fk_page_images_page FOREIGN KEY (page_id) REFERENCES pages (id),
    CONSTRAINT fk_page_images_uploaded_by FOREIGN KEY (uploaded_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- pages.current_image_id는 같은 페이지의 사진만 가리킬 수 있다 (current_image_id가 null이면 검사하지 않음)
ALTER TABLE pages
    ADD CONSTRAINT fk_pages_current_image FOREIGN KEY (current_image_id, id) REFERENCES page_images (id, page_id);

-- ───────── 작업 큐 ─────────

CREATE TABLE jobs (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    type         VARCHAR(30)  NOT NULL COMMENT 'OCR|PROOFREAD|METADATA|HWP_EXPORT',
    project_id   BIGINT       NOT NULL,
    page_id      BIGINT       NULL     COMMENT 'OCR, PROOFREAD일 때만',
    image_id     BIGINT       NULL     COMMENT 'OCR, PROOFREAD일 때 대상 사진',
    status       VARCHAR(30)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING|RUNNING|DONE|FAILED|CANCELED',
    -- 대기·진행 중일 때만 값이 생겨 같은 대상의 중복 등록을 막는다 (끝나면 NULL → UNIQUE에 걸리지 않음)
    active_key   VARCHAR(100) GENERATED ALWAYS AS (
                     CASE WHEN status IN ('PENDING', 'RUNNING')
                          THEN CONCAT(type, ':', project_id, ':', IFNULL(page_id, 0)) END
                 ) STORED,
    payload      JSON         NULL     COMMENT '입력 정보 (S3 키 등)',
    result_key   VARCHAR(512) NULL     COMMENT '워커가 S3에 올린 결과 경로',
    worker_id    VARCHAR(100) NULL     COMMENT '지금 선점한 워커',
    attempts     INT          NOT NULL DEFAULT 0 COMMENT '선점할 때마다 +1',
    max_attempts INT          NOT NULL DEFAULT 3 COMMENT '재처리 시 attempts + 3',
    available_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '이 시각 이후에만 선점',
    locked_at    DATETIME     NULL,
    heartbeat_at DATETIME     NULL,
    started_at   DATETIME     NULL     COMMENT '처음 선점된 시각',
    finished_at  DATETIME     NULL     COMMENT 'DONE, FAILED, CANCELED가 된 시각',
    last_error   TEXT         NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_jobs_active (active_key),
    KEY idx_jobs_type_status_created (type, status, created_at),
    KEY idx_jobs_project (project_id),
    KEY idx_jobs_page (page_id),
    CONSTRAINT fk_jobs_project FOREIGN KEY (project_id) REFERENCES projects (id),
    CONSTRAINT fk_jobs_page FOREIGN KEY (page_id) REFERENCES pages (id),
    -- 대상 사진은 같은 페이지의 사진이어야 한다
    CONSTRAINT fk_jobs_image FOREIGN KEY (image_id, page_id) REFERENCES page_images (id, page_id),
    -- OCR/PROOFREAD는 페이지·사진 필수, METADATA/HWP_EXPORT는 둘 다 없음
    CONSTRAINT ck_jobs_target CHECK (
        (type IN ('OCR', 'PROOFREAD') AND page_id IS NOT NULL AND image_id IS NOT NULL)
        OR (type IN ('METADATA', 'HWP_EXPORT') AND page_id IS NULL AND image_id IS NULL)
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE job_attempts (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    job_id        BIGINT       NOT NULL,
    attempt_no    INT          NOT NULL COMMENT '선점 시점의 jobs.attempts 값',
    worker_id     VARCHAR(100) NOT NULL,
    started_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at   DATETIME     NULL,
    result        VARCHAR(30)  NULL     COMMENT 'SUCCESS|FAILED|TIMEOUT|CANCELED. 진행 중이면 null',
    error_message TEXT         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_attempts_job_attempt (job_id, attempt_no),
    CONSTRAINT fk_job_attempts_job FOREIGN KEY (job_id) REFERENCES jobs (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE page_texts (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    page_id      BIGINT        NOT NULL,
    version      INT           NOT NULL COMMENT '페이지 안에서 1부터 증가',
    kind         VARCHAR(30)   NOT NULL COMMENT 'OCR|PROOF|HUMAN',
    image_id     BIGINT        NOT NULL COMMENT '어느 사진에서 나온 텍스트인지',
    base_version INT           NULL     COMMENT 'HUMAN 정정 시 기준 버전',
    md_key       VARCHAR(512)  NOT NULL,
    meta_key     VARCHAR(512)  NULL,
    confidence   DECIMAL(5, 4) NULL,
    job_id       BIGINT        NULL     COMMENT 'OCR, PROOF일 때',
    created_by   BIGINT        NULL     COMMENT 'HUMAN일 때',
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_page_texts_page_version (page_id, version),
    CONSTRAINT fk_page_texts_page FOREIGN KEY (page_id) REFERENCES pages (id),
    -- 텍스트의 사진은 같은 페이지의 사진이어야 한다
    CONSTRAINT fk_page_texts_image FOREIGN KEY (image_id, page_id) REFERENCES page_images (id, page_id),
    CONSTRAINT fk_page_texts_job FOREIGN KEY (job_id) REFERENCES jobs (id),
    CONSTRAINT fk_page_texts_created_by FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ───────── 산출물·로그 ─────────

CREATE TABLE metadata_versions (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    project_id   BIGINT       NOT NULL,
    version      INT          NOT NULL COMMENT '프로젝트 안에서 1부터',
    source       VARCHAR(30)  NOT NULL COMMENT 'RULE|HUMAN',
    base_version INT          NULL     COMMENT 'HUMAN 수정 시 기준 버전',
    s3_key       VARCHAR(512) NOT NULL COMMENT '블록 단위 json',
    job_id       BIGINT       NULL     COMMENT 'RULE일 때 만든 작업',
    created_by   BIGINT       NULL     COMMENT 'HUMAN일 때 고친 사람',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_metadata_versions_project_version (project_id, version),
    -- book_files 복합 외래키(같은 책의 메타데이터만)의 참조 대상
    UNIQUE KEY uk_metadata_versions_id_project (id, project_id),
    CONSTRAINT fk_metadata_versions_project FOREIGN KEY (project_id) REFERENCES projects (id),
    CONSTRAINT fk_metadata_versions_job FOREIGN KEY (job_id) REFERENCES jobs (id),
    CONSTRAINT fk_metadata_versions_created_by FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE book_files (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    project_id          BIGINT       NOT NULL,
    version             INT          NOT NULL COMMENT '프로젝트 안에서 1부터',
    metadata_version_id BIGINT       NOT NULL COMMENT '어느 메타데이터 버전으로 만든 파일인지',
    format              VARCHAR(30)  NOT NULL COMMENT 'HWP|HWPX',
    s3_key              VARCHAR(512) NOT NULL,
    job_id              BIGINT       NULL     COMMENT '변환한 작업',
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_book_files_project_version (project_id, version),
    CONSTRAINT fk_book_files_project FOREIGN KEY (project_id) REFERENCES projects (id),
    -- 완성 파일은 같은 책의 메타데이터 버전만 가리킬 수 있다
    CONSTRAINT fk_book_files_metadata_version FOREIGN KEY (metadata_version_id, project_id)
        REFERENCES metadata_versions (id, project_id),
    CONSTRAINT fk_book_files_job FOREIGN KEY (job_id) REFERENCES jobs (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE export_logs (
    id           BIGINT   NOT NULL AUTO_INCREMENT,
    book_file_id BIGINT   NOT NULL,
    exported_by  BIGINT   NOT NULL,
    exported_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_export_logs_book_file (book_file_id),
    CONSTRAINT fk_export_logs_book_file FOREIGN KEY (book_file_id) REFERENCES book_files (id),
    CONSTRAINT fk_export_logs_exported_by FOREIGN KEY (exported_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE notification_logs (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    type       VARCHAR(30)  NOT NULL
                   COMMENT 'EMAIL_CODE|SIGNUP_REQUEST|APPROVAL_RESULT|REVIEW_REQUEST|BUILD_DONE|JOB_FAILED',
    user_id    BIGINT       NULL     COMMENT '받는 사람. 운영 주소로 보낼 때만 null',
    email      VARCHAR(255) NOT NULL COMMENT '보낸 시점의 주소',
    project_id BIGINT       NULL,
    status     VARCHAR(30)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING|SENT|FAILED',
    attempts   INT          NOT NULL DEFAULT 0,
    last_error TEXT         NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at    DATETIME     NULL,
    PRIMARY KEY (id),
    KEY idx_notification_logs_status_created (status, created_at),
    CONSTRAINT fk_notification_logs_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_notification_logs_project FOREIGN KEY (project_id) REFERENCES projects (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
