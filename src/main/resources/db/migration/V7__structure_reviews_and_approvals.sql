-- 웹 요청 대응 (2026-12-09)
-- 1. 쪽별 구조 확인: 구조 검수(METADATA_REVIEW)에서 사람이 "이 쪽 구조를 확인했다"고 표시한 기록. 쪽마다 한 줄, 확인을 풀면 행을 지운다.
--    구조를 저장할 때 블록이 실제로 바뀐 쪽의 행은 서버가 지운다.
-- 2. 완성 파일의 최종 승인 기록: 완료한 책을 다시 열어(reopen) 고친 뒤 새 파일을 승인해도 예전 파일의 승인 기록이 남게 한다.

CREATE TABLE page_structure_reviews (
    page_id          BIGINT   NOT NULL,
    metadata_version INT      NOT NULL COMMENT '확인할 때 본 구조 버전 (metadata_versions.version)',
    checked_by       BIGINT   NOT NULL,
    checked_at       DATETIME NOT NULL,
    PRIMARY KEY (page_id),
    CONSTRAINT fk_page_structure_reviews_page FOREIGN KEY (page_id) REFERENCES pages (id),
    CONSTRAINT fk_page_structure_reviews_checked_by FOREIGN KEY (checked_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE book_files
    ADD COLUMN approved_by BIGINT   NULL COMMENT '이 파일을 최종 승인한 사람' AFTER job_id,
    ADD COLUMN approved_at DATETIME NULL COMMENT '최종 승인 시각' AFTER approved_by,
    ADD CONSTRAINT fk_book_files_approved_by FOREIGN KEY (approved_by) REFERENCES users (id);

-- 지금 완료된 책은 최신 파일을 승인한 것이므로 책의 승인 기록을 옮긴다
UPDATE book_files f
    JOIN books b ON b.id = f.book_id
    JOIN (SELECT book_id, MAX(version) AS max_version FROM book_files GROUP BY book_id) latest
        ON latest.book_id = f.book_id AND latest.max_version = f.version
SET f.approved_by = b.final_approved_by,
    f.approved_at = b.final_approved_at
WHERE b.status = 'COMPLETED'
  AND b.final_approved_at IS NOT NULL;
