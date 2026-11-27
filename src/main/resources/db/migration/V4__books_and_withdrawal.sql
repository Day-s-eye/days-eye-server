-- 한 프로젝트에 여러 권 (2026-11-27 결정): 프로젝트는 묶음, 촬영·검수·메타데이터·변환·최종 승인은 책마다.
-- 기존 프로젝트마다 같은 id의 책 1권을 만들어 도서 정보·진행 상태를 옮긴다.
-- 책 id = 원래 프로젝트 id라서 pages·jobs·metadata_versions·book_files·notification_logs는 값은 그대로 두고 컬럼 이름만 book_id로 바꾼다.
-- 회원 탈퇴: users.withdrawn_at 추가.

-- ───────── 1. books ─────────

CREATE TABLE books (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    project_id        BIGINT       NOT NULL,
    title             VARCHAR(255) NOT NULL,
    author            VARCHAR(255) NULL,
    publisher         VARCHAR(255) NULL,
    isbn              VARCHAR(20)  NULL,
    cover_key         VARCHAR(512) NULL     COMMENT '표지 S3 키 books/{id}/cover.{jpg|png}',
    status            VARCHAR(30)  NOT NULL DEFAULT 'CAPTURING'
                          COMMENT 'CAPTURING|METADATA_RUNNING|METADATA_REVIEW|CONVERTING|FINAL_REVIEW|COMPLETED',
    final_approved_by BIGINT       NULL,
    final_approved_at DATETIME     NULL,
    deleted_at        DATETIME     NULL     COMMENT '책 한 권만 지운 시각 (프로젝트 삭제는 projects.deleted_at)',
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_books_project_deleted (project_id, deleted_at),
    KEY idx_books_status (status),
    CONSTRAINT fk_books_project FOREIGN KEY (project_id) REFERENCES projects (id),
    CONSTRAINT fk_books_final_approved_by FOREIGN KEY (final_approved_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO books (id, project_id, title, author, publisher, isbn, cover_key, status,
                   final_approved_by, final_approved_at, created_at, updated_at)
SELECT id, id, book_title, author, publisher, isbn, cover_key, status,
       final_approved_by, final_approved_at, created_at, updated_at
FROM projects;

-- ───────── 2. 프로젝트를 가리키던 외래키를 먼저 끊는다 ─────────

ALTER TABLE book_files DROP FOREIGN KEY fk_book_files_metadata_version;
ALTER TABLE book_files DROP FOREIGN KEY fk_book_files_project;
ALTER TABLE metadata_versions DROP FOREIGN KEY fk_metadata_versions_project;
ALTER TABLE pages DROP FOREIGN KEY fk_pages_project;
ALTER TABLE jobs DROP FOREIGN KEY fk_jobs_project;
ALTER TABLE notification_logs DROP FOREIGN KEY fk_notification_logs_project;

-- ───────── 3. project_id → book_id ─────────

ALTER TABLE pages RENAME COLUMN project_id TO book_id;
ALTER TABLE pages RENAME INDEX uk_pages_project_seq TO uk_pages_book_seq;
ALTER TABLE pages RENAME INDEX idx_pages_project_status TO idx_pages_book_status;
ALTER TABLE pages ADD CONSTRAINT fk_pages_book FOREIGN KEY (book_id) REFERENCES books (id);

-- 생성 컬럼이 project_id를 쓰므로 지웠다가 같은 규칙(book_id)으로 다시 만든다
ALTER TABLE jobs DROP COLUMN active_key;
ALTER TABLE jobs RENAME COLUMN project_id TO book_id;
ALTER TABLE jobs RENAME INDEX idx_jobs_project TO idx_jobs_book;
ALTER TABLE jobs
    ADD COLUMN active_key VARCHAR(100) GENERATED ALWAYS AS (
        CASE WHEN status IN ('PENDING', 'RUNNING')
             THEN CONCAT(type, ':', book_id, ':', IFNULL(page_id, 0)) END
    ) STORED AFTER status,
    ADD UNIQUE KEY uk_jobs_active (active_key);
ALTER TABLE jobs ADD CONSTRAINT fk_jobs_book FOREIGN KEY (book_id) REFERENCES books (id);

ALTER TABLE metadata_versions RENAME COLUMN project_id TO book_id;
ALTER TABLE metadata_versions RENAME INDEX uk_metadata_versions_project_version TO uk_metadata_versions_book_version;
ALTER TABLE metadata_versions RENAME INDEX uk_metadata_versions_id_project TO uk_metadata_versions_id_book;
ALTER TABLE metadata_versions ADD CONSTRAINT fk_metadata_versions_book FOREIGN KEY (book_id) REFERENCES books (id);

ALTER TABLE book_files RENAME COLUMN project_id TO book_id;
ALTER TABLE book_files RENAME INDEX uk_book_files_project_version TO uk_book_files_book_version;
ALTER TABLE book_files ADD CONSTRAINT fk_book_files_book FOREIGN KEY (book_id) REFERENCES books (id);
-- 완성 파일은 같은 책의 메타데이터 버전만 가리킬 수 있다
ALTER TABLE book_files ADD CONSTRAINT fk_book_files_metadata_version
    FOREIGN KEY (metadata_version_id, book_id) REFERENCES metadata_versions (id, book_id);

ALTER TABLE notification_logs RENAME COLUMN project_id TO book_id;
ALTER TABLE notification_logs ADD CONSTRAINT fk_notification_logs_book FOREIGN KEY (book_id) REFERENCES books (id);

-- ───────── 4. 프로젝트에는 묶음 정보만 ─────────

ALTER TABLE projects DROP FOREIGN KEY fk_projects_final_approved_by;
ALTER TABLE projects DROP INDEX idx_projects_status;
ALTER TABLE projects
    DROP COLUMN book_title,
    DROP COLUMN author,
    DROP COLUMN publisher,
    DROP COLUMN isbn,
    DROP COLUMN cover_key,
    DROP COLUMN status,
    DROP COLUMN final_approved_by,
    DROP COLUMN final_approved_at;
ALTER TABLE projects MODIFY COLUMN deleted_at DATETIME NULL COMMENT '값이 있으면 삭제된 프로젝트 (그 아래 책·페이지까지 모든 API에서 404)';

-- ───────── 5. 회원 탈퇴 ─────────

ALTER TABLE users
    ADD COLUMN withdrawn_at DATETIME NULL COMMENT '회원 탈퇴 시각. 이름·이메일은 익명 값, 로그인 수단은 지워짐' AFTER last_login_at;
