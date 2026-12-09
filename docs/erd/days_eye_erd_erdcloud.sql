-- Days eye ERD (ERDCloud 가져오기용, ERDCloud 내보내기 형식)

CREATE TABLE `users` (
	`id`	BIGINT	NOT NULL,
	`name`	VARCHAR(50)	NOT NULL	COMMENT '소셜 가입 시 추가 정보 입력 단계에서 확인',
	`email`	VARCHAR(255)	NOT NULL	COMMENT '소문자로 저장 (앞뒤 공백 제거)',
	`org`	VARCHAR(100)	NULL	COMMENT '소속 기관 (SVR-005)',
	`approval_status`	VARCHAR(30)	NOT NULL	DEFAULT 'PENDING'	COMMENT '[PENDING|APPROVED|REJECTED]',
	`role`	VARCHAR(30)	NULL	COMMENT '[PRODUCER|ADMIN] 승인 시 관리자가 지정. 미승인이면 null',
	`processed_by`	BIGINT	NULL	COMMENT '마지막으로 승인·반려·승인 해제한 관리자',
	`processed_at`	DATETIME	NULL	COMMENT '마지막 승인·반려·승인 해제 시각',
	`reject_reason`	VARCHAR(255)	NULL,
	`terms_agreed_at`	DATETIME	NOT NULL	COMMENT '소셜 가입도 약관 동의 단계를 거침',
	`last_login_at`	DATETIME	NULL	COMMENT '로그인 방식과 관계없이 기록 (SVR-001)',
	`withdrawn_at`	DATETIME	NULL	COMMENT '회원 탈퇴 시각. 값이 있으면 이름·이메일·소속은 익명 값으로 바뀌어 있고 로그인 수단(local_credentials, social_accounts)은 지워짐',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `local_credentials` (
	`user_id`	BIGINT	NOT NULL	COMMENT 'users.id와 1:1. 아이디로 가입한 사람만 행이 있음',
	`login_id`	VARCHAR(50)	NOT NULL,
	`password_hash`	VARCHAR(100)	NOT NULL	COMMENT 'BCrypt',
	`failed_login_count`	INT	NOT NULL	DEFAULT 0	COMMENT '로그인·비밀번호 변경에서 비밀번호가 틀리면 +1. 5회면 10분 잠금. 성공·재설정·잠금 만료 시 0',
	`locked_until`	DATETIME	NULL	COMMENT '연속 실패 잠금 (SVR-001)',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `social_accounts` (
	`id`	BIGINT	NOT NULL,
	`user_id`	BIGINT	NOT NULL,
	`provider`	VARCHAR(30)	NOT NULL	COMMENT '[GOOGLE|APPLE]',
	`provider_subject`	VARCHAR(255)	NOT NULL	COMMENT 'ID 토큰의 sub',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `refresh_tokens` (
	`id`	BIGINT	NOT NULL,
	`user_id`	BIGINT	NOT NULL,
	`token_hash`	CHAR(64)	NOT NULL	COMMENT 'SHA-256. 원문은 저장하지 않음',
	`expires_at`	DATETIME	NOT NULL	COMMENT '발급 + 14일',
	`revoked_at`	DATETIME	NULL	COMMENT '로그아웃, 재발급(회전), 비밀번호 변경·재설정, 가입 반려 시 기록',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `email_codes` (
	`id`	BIGINT	NOT NULL,
	`email`	VARCHAR(255)	NOT NULL,
	`purpose`	VARCHAR(30)	NOT NULL	COMMENT '[FIND_ID|RESET_PW]',
	`code_hash`	CHAR(64)	NOT NULL,
	`attempt_count`	INT	NOT NULL	DEFAULT 0	COMMENT '대입 공격 방지용 시도 횟수 제한',
	`expires_at`	DATETIME	NOT NULL,
	`used_at`	DATETIME	NULL,
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `projects` (
	`id`	BIGINT	NOT NULL,
	`owner_id`	BIGINT	NOT NULL,
	`name`	VARCHAR(100)	NOT NULL,
	`deleted_at`	DATETIME	NULL	COMMENT '삭제 시각. 값이 있으면 삭제된 프로젝트 (삭제 표시 방식). 그 아래 책·페이지까지 모든 API에서 없는 것으로 취급',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `books` (
	`id`	BIGINT	NOT NULL,
	`project_id`	BIGINT	NOT NULL,
	`title`	VARCHAR(255)	NOT NULL,
	`author`	VARCHAR(255)	NULL,
	`publisher`	VARCHAR(255)	NULL,
	`isbn`	VARCHAR(20)	NULL,
	`publish_year`	INT	NULL	COMMENT '출판 연도 (V5). 도서 검색 결과로 채우고 사람이 확인·수정. API에서 1000~2100만 받음',
	`cover_key`	VARCHAR(512)	NULL	COMMENT '표지 이미지 S3 키 (WEB-005)',
	`status`	VARCHAR(30)	NOT NULL	DEFAULT 'CAPTURING'	COMMENT '[CAPTURING|METADATA_RUNNING|METADATA_REVIEW|CONVERTING|FINAL_REVIEW|COMPLETED]',
	`final_approved_by`	BIGINT	NULL,
	`final_approved_at`	DATETIME	NULL,
	`deleted_at`	DATETIME	NULL	COMMENT '책 한 권만 지운 시각. 프로젝트가 삭제돼도(projects.deleted_at) 없는 것으로 취급',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `pages` (
	`id`	BIGINT	NOT NULL,
	`book_id`	BIGINT	NOT NULL,
	`seq`	INT	NOT NULL	COMMENT '촬영 순번. 재촬영해도 유지. 사진 이동·삭제 때는 빈칸 없이 다시 매김',
	`current_image_id`	BIGINT	NULL	COMMENT '지금 쓰는 사진. 업로드 트랜잭션 안에서 바로 채움',
	`status`	VARCHAR(30)	NOT NULL	DEFAULT 'UPLOADED'	COMMENT '[UPLOADED|OCR_DONE|PROOF_DONE|VERIFIED|RETAKE_REQUESTED|CORRECTION_PENDING]',
	`review_result`	VARCHAR(30)	NULL	COMMENT '[O|X_PHOTO|X_TEXT] 최신 판정. 재촬영 시 초기화',
	`reviewed_by`	BIGINT	NULL,
	`reviewed_at`	DATETIME	NULL,
	`detected_page_no`	VARCHAR(20)	NULL	COMMENT '현재 사진의 OCR이 찾은 쪽번호 (AI-003). 인쇄 번호 없으면 null',
	`proof_skipped`	BOOLEAN	NOT NULL	DEFAULT false	COMMENT '교열 반복 실패로 OCR 결과를 그대로 넘긴 경우 (AI-005)',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `page_images` (
	`id`	BIGINT	NOT NULL,
	`page_id`	BIGINT	NOT NULL,
	`version`	INT	NOT NULL	COMMENT '페이지 안에서 1부터. 재촬영마다 +1',
	`image_key`	VARCHAR(512)	NOT NULL,
	`thumb_key`	VARCHAR(512)	NOT NULL,
	`capture_mode`	VARCHAR(30)	NOT NULL	COMMENT '[SINGLE|DOUBLE] 1쪽 사진인지, 2쪽 사진을 앱이 잘라 보낸 것인지',
	`client_ref`	VARCHAR(64)	NULL	COMMENT '앱이 사진마다 만든 고유 ID (V6, 선택). 응답을 못 받고 다시 보낼 때 중복 저장 방지',
	`uploaded_by`	BIGINT	NOT NULL,
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `page_texts` (
	`id`	BIGINT	NOT NULL,
	`page_id`	BIGINT	NOT NULL,
	`version`	INT	NOT NULL	COMMENT '페이지 안에서 1부터 증가. 최신 = 유효한 것 중 최대',
	`kind`	VARCHAR(30)	NOT NULL	COMMENT '[OCR|PROOF|HUMAN]',
	`image_id`	BIGINT	NOT NULL	COMMENT '어느 사진에서 나온 텍스트인지. pages.current_image_id와 다르면 이전 사진의 결과',
	`base_version`	INT	NULL	COMMENT 'HUMAN 정정 시 기준 버전 (SVR-012 충돌 검사)',
	`md_key`	VARCHAR(512)	NOT NULL,
	`meta_key`	VARCHAR(512)	NULL	COMMENT 'json: 신뢰도, 쪽번호, 줄 좌표 등',
	`confidence`	DECIMAL(5,4)	NULL	COMMENT '목록 표시용으로 json에서 복사',
	`job_id`	BIGINT	NULL	COMMENT 'OCR, PROOF일 때',
	`created_by`	BIGINT	NULL	COMMENT 'HUMAN일 때',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `jobs` (
	`id`	BIGINT	NOT NULL,
	`type`	VARCHAR(30)	NOT NULL	COMMENT '[OCR|PROOFREAD|METADATA|HWP_EXPORT]',
	`book_id`	BIGINT	NOT NULL	COMMENT '모든 작업은 어느 책의 작업인지 기록',
	`page_id`	BIGINT	NULL	COMMENT 'OCR, PROOFREAD일 때만. METADATA, HWP_EXPORT는 null',
	`image_id`	BIGINT	NULL	COMMENT 'OCR, PROOFREAD일 때 대상 사진. 현재 사진이 아니면 늦은 결과를 버림',
	`status`	VARCHAR(30)	NOT NULL	DEFAULT 'PENDING'	COMMENT '[PENDING|RUNNING|DONE|FAILED|CANCELED]',
	`active_key`	VARCHAR(100)	NULL	COMMENT '생성 컬럼. PENDING/RUNNING일 때만 값이 있음 → 같은 대상 중복 등록 방지',
	`payload`	JSON	NULL	COMMENT '입력 정보 (S3 키 등)',
	`result_key`	VARCHAR(512)	NULL	COMMENT '워커가 S3에 올린 결과 경로 (md, json 공통 접두사)',
	`worker_id`	VARCHAR(100)	NULL	COMMENT '지금 선점한 워커. 완료 보고 시 본인 작업인지 확인',
	`attempts`	INT	NOT NULL	DEFAULT 0	COMMENT '선점할 때마다 +1',
	`max_attempts`	INT	NOT NULL	DEFAULT 3,
	`available_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '이 시각 이후에만 선점 가능. 실패 후 재시도 간격용',
	`locked_at`	DATETIME	NULL,
	`heartbeat_at`	DATETIME	NULL,
	`started_at`	DATETIME	NULL	COMMENT '처음 선점된 시각. 작업 전달 지표(업로드→워커 시작 5초) 측정용',
	`finished_at`	DATETIME	NULL	COMMENT 'DONE, FAILED, CANCELED가 된 시각',
	`last_error`	TEXT	NULL	COMMENT '마지막 실패 사유. 시도별 사유는 job_attempts',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 시 자동 갱신 (ON UPDATE CURRENT_TIMESTAMP)'
);

CREATE TABLE `job_attempts` (
	`id`	BIGINT	NOT NULL,
	`job_id`	BIGINT	NOT NULL,
	`attempt_no`	INT	NOT NULL	COMMENT '선점 시점의 jobs.attempts 값 (1, 2, 3)',
	`worker_id`	VARCHAR(100)	NOT NULL,
	`started_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`finished_at`	DATETIME	NULL	COMMENT '끝나지 않았으면 null',
	`result`	VARCHAR(30)	NULL	COMMENT '[SUCCESS|FAILED|TIMEOUT|CANCELED] 진행 중이면 null',
	`error_message`	TEXT	NULL
);

CREATE TABLE `page_structure_reviews` (
	`page_id`	BIGINT	NOT NULL,
	`metadata_version`	INT	NOT NULL	COMMENT '확인할 때 본 구조 버전 (metadata_versions.version)',
	`checked_by`	BIGINT	NOT NULL,
	`checked_at`	DATETIME	NOT NULL
);

CREATE TABLE `metadata_versions` (
	`id`	BIGINT	NOT NULL,
	`book_id`	BIGINT	NOT NULL,
	`version`	INT	NOT NULL	COMMENT '책 안에서 1부터. 수정할 때마다 +1',
	`source`	VARCHAR(30)	NOT NULL	COMMENT '[RULE|HUMAN] RULE = 워커 생성, HUMAN = 검수자 수정본',
	`base_version`	INT	NULL	COMMENT 'HUMAN 수정 시 기준 버전 (SVR-014 충돌 검사)',
	`s3_key`	VARCHAR(512)	NOT NULL	COMMENT '블록 단위 json (biblio, blocks, 워커가 남긴 checks)',
	`job_id`	BIGINT	NULL	COMMENT 'RULE일 때 만든 작업',
	`created_by`	BIGINT	NULL	COMMENT 'HUMAN일 때 고친 사람',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `book_files` (
	`id`	BIGINT	NOT NULL,
	`book_id`	BIGINT	NOT NULL,
	`version`	INT	NOT NULL	COMMENT '책 안에서 1부터. 다시 변환할 때마다 +1',
	`metadata_version_id`	BIGINT	NOT NULL	COMMENT '어느 메타데이터 버전으로 만든 파일인지',
	`format`	VARCHAR(30)	NOT NULL	COMMENT '[HWP|HWPX] HWP 또는 HWPX (형식 미정이라 컬럼으로 둠)',
	`s3_key`	VARCHAR(512)	NOT NULL,
	`job_id`	BIGINT	NULL	COMMENT '변환한 작업',
	`approved_by`	BIGINT	NULL	COMMENT '이 파일을 최종 승인한 사람 (서버가 기록, 2026-12-09)',
	`approved_at`	DATETIME	NULL	COMMENT '최종 승인 시각. 완료 후 다시 열어(reopen) 새 파일을 승인해도 예전 파일의 기록은 남음',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `export_logs` (
	`id`	BIGINT	NOT NULL,
	`book_file_id`	BIGINT	NOT NULL	COMMENT '내려받은 파일. 책은 이 파일을 통해 알 수 있음',
	`exported_by`	BIGINT	NOT NULL,
	`exported_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE `notification_logs` (
	`id`	BIGINT	NOT NULL,
	`type`	VARCHAR(30)	NOT NULL	COMMENT '[EMAIL_CODE|SIGNUP_REQUEST|APPROVAL_RESULT|REVIEW_REQUEST|BUILD_DONE|JOB_FAILED]',
	`user_id`	BIGINT	NULL	COMMENT '받는 사람. 사용자가 아닌 운영 주소로 보낼 때만 null',
	`email`	VARCHAR(255)	NOT NULL	COMMENT '보낸 시점의 주소 (나중에 사용자가 이메일을 바꿔도 기록 유지)',
	`book_id`	BIGINT	NULL	COMMENT '책 관련 알림(변환 완료, 작업 실패)일 때만',
	`status`	VARCHAR(30)	NOT NULL	DEFAULT 'PENDING'	COMMENT '[PENDING|SENT|FAILED]',
	`attempts`	INT	NOT NULL	DEFAULT 0,
	`last_error`	TEXT	NULL	COMMENT '마지막 실패 사유',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP,
	`sent_at`	DATETIME	NULL
);

ALTER TABLE `users` ADD CONSTRAINT `PK_USERS` PRIMARY KEY (`id`);
ALTER TABLE `local_credentials` ADD CONSTRAINT `PK_LOCAL_CREDENTIALS` PRIMARY KEY (`user_id`);
ALTER TABLE `social_accounts` ADD CONSTRAINT `PK_SOCIAL_ACCOUNTS` PRIMARY KEY (`id`);
ALTER TABLE `refresh_tokens` ADD CONSTRAINT `PK_REFRESH_TOKENS` PRIMARY KEY (`id`);
ALTER TABLE `email_codes` ADD CONSTRAINT `PK_EMAIL_CODES` PRIMARY KEY (`id`);
ALTER TABLE `projects` ADD CONSTRAINT `PK_PROJECTS` PRIMARY KEY (`id`);
ALTER TABLE `books` ADD CONSTRAINT `PK_BOOKS` PRIMARY KEY (`id`);
ALTER TABLE `pages` ADD CONSTRAINT `PK_PAGES` PRIMARY KEY (`id`);
ALTER TABLE `page_images` ADD CONSTRAINT `PK_PAGE_IMAGES` PRIMARY KEY (`id`);
ALTER TABLE `page_texts` ADD CONSTRAINT `PK_PAGE_TEXTS` PRIMARY KEY (`id`);
ALTER TABLE `jobs` ADD CONSTRAINT `PK_JOBS` PRIMARY KEY (`id`);
ALTER TABLE `job_attempts` ADD CONSTRAINT `PK_JOB_ATTEMPTS` PRIMARY KEY (`id`);
ALTER TABLE `page_structure_reviews` ADD CONSTRAINT `PK_PAGE_STRUCTURE_REVIEWS` PRIMARY KEY (`page_id`);
ALTER TABLE `metadata_versions` ADD CONSTRAINT `PK_METADATA_VERSIONS` PRIMARY KEY (`id`);
ALTER TABLE `book_files` ADD CONSTRAINT `PK_BOOK_FILES` PRIMARY KEY (`id`);
ALTER TABLE `export_logs` ADD CONSTRAINT `PK_EXPORT_LOGS` PRIMARY KEY (`id`);
ALTER TABLE `notification_logs` ADD CONSTRAINT `PK_NOTIFICATION_LOGS` PRIMARY KEY (`id`);

ALTER TABLE `users` ADD CONSTRAINT `UQ_users_1` UNIQUE (`email`);
ALTER TABLE `local_credentials` ADD CONSTRAINT `UQ_local_credentials_1` UNIQUE (`login_id`);
ALTER TABLE `social_accounts` ADD CONSTRAINT `UQ_social_accounts_1` UNIQUE (`provider`, `provider_subject`);
ALTER TABLE `refresh_tokens` ADD CONSTRAINT `UQ_refresh_tokens_1` UNIQUE (`token_hash`);
ALTER TABLE `pages` ADD CONSTRAINT `UQ_pages_1` UNIQUE (`book_id`, `seq`);
ALTER TABLE `page_images` ADD CONSTRAINT `UQ_page_images_1` UNIQUE (`page_id`, `version`);
ALTER TABLE `page_images` ADD CONSTRAINT `UQ_page_images_2` UNIQUE (`uploaded_by`, `client_ref`);
ALTER TABLE `page_texts` ADD CONSTRAINT `UQ_page_texts_1` UNIQUE (`page_id`, `version`);
ALTER TABLE `jobs` ADD CONSTRAINT `UQ_jobs_1` UNIQUE (`active_key`);
ALTER TABLE `job_attempts` ADD CONSTRAINT `UQ_job_attempts_1` UNIQUE (`job_id`, `attempt_no`);
ALTER TABLE `metadata_versions` ADD CONSTRAINT `UQ_metadata_versions_1` UNIQUE (`book_id`, `version`);
ALTER TABLE `book_files` ADD CONSTRAINT `UQ_book_files_1` UNIQUE (`book_id`, `version`);

ALTER TABLE `users` ADD CONSTRAINT `FK_users_TO_users_1` FOREIGN KEY (`processed_by`) REFERENCES `users` (`id`);
ALTER TABLE `local_credentials` ADD CONSTRAINT `FK_users_TO_local_credentials_1` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
ALTER TABLE `social_accounts` ADD CONSTRAINT `FK_users_TO_social_accounts_1` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
ALTER TABLE `refresh_tokens` ADD CONSTRAINT `FK_users_TO_refresh_tokens_1` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
ALTER TABLE `projects` ADD CONSTRAINT `FK_users_TO_projects_1` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`);
ALTER TABLE `books` ADD CONSTRAINT `FK_projects_TO_books_1` FOREIGN KEY (`project_id`) REFERENCES `projects` (`id`);
ALTER TABLE `books` ADD CONSTRAINT `FK_users_TO_books_1` FOREIGN KEY (`final_approved_by`) REFERENCES `users` (`id`);
ALTER TABLE `pages` ADD CONSTRAINT `FK_books_TO_pages_1` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);
ALTER TABLE `pages` ADD CONSTRAINT `FK_page_images_TO_pages_1` FOREIGN KEY (`current_image_id`) REFERENCES `page_images` (`id`);
ALTER TABLE `pages` ADD CONSTRAINT `FK_users_TO_pages_1` FOREIGN KEY (`reviewed_by`) REFERENCES `users` (`id`);
ALTER TABLE `page_images` ADD CONSTRAINT `FK_pages_TO_page_images_1` FOREIGN KEY (`page_id`) REFERENCES `pages` (`id`);
ALTER TABLE `page_images` ADD CONSTRAINT `FK_users_TO_page_images_1` FOREIGN KEY (`uploaded_by`) REFERENCES `users` (`id`);
ALTER TABLE `page_texts` ADD CONSTRAINT `FK_pages_TO_page_texts_1` FOREIGN KEY (`page_id`) REFERENCES `pages` (`id`);
ALTER TABLE `page_texts` ADD CONSTRAINT `FK_page_images_TO_page_texts_1` FOREIGN KEY (`image_id`) REFERENCES `page_images` (`id`);
ALTER TABLE `page_texts` ADD CONSTRAINT `FK_jobs_TO_page_texts_1` FOREIGN KEY (`job_id`) REFERENCES `jobs` (`id`);
ALTER TABLE `page_texts` ADD CONSTRAINT `FK_users_TO_page_texts_1` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`);
ALTER TABLE `jobs` ADD CONSTRAINT `FK_books_TO_jobs_1` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);
ALTER TABLE `jobs` ADD CONSTRAINT `FK_pages_TO_jobs_1` FOREIGN KEY (`page_id`) REFERENCES `pages` (`id`);
ALTER TABLE `jobs` ADD CONSTRAINT `FK_page_images_TO_jobs_1` FOREIGN KEY (`image_id`) REFERENCES `page_images` (`id`);
ALTER TABLE `job_attempts` ADD CONSTRAINT `FK_jobs_TO_job_attempts_1` FOREIGN KEY (`job_id`) REFERENCES `jobs` (`id`);
ALTER TABLE `page_structure_reviews` ADD CONSTRAINT `FK_pages_TO_page_structure_reviews_1` FOREIGN KEY (`page_id`) REFERENCES `pages` (`id`);
ALTER TABLE `page_structure_reviews` ADD CONSTRAINT `FK_users_TO_page_structure_reviews_1` FOREIGN KEY (`checked_by`) REFERENCES `users` (`id`);
ALTER TABLE `metadata_versions` ADD CONSTRAINT `FK_books_TO_metadata_versions_1` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);
ALTER TABLE `metadata_versions` ADD CONSTRAINT `FK_jobs_TO_metadata_versions_1` FOREIGN KEY (`job_id`) REFERENCES `jobs` (`id`);
ALTER TABLE `metadata_versions` ADD CONSTRAINT `FK_users_TO_metadata_versions_1` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`);
ALTER TABLE `book_files` ADD CONSTRAINT `FK_books_TO_book_files_1` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);
ALTER TABLE `book_files` ADD CONSTRAINT `FK_metadata_versions_TO_book_files_1` FOREIGN KEY (`metadata_version_id`) REFERENCES `metadata_versions` (`id`);
ALTER TABLE `book_files` ADD CONSTRAINT `FK_jobs_TO_book_files_1` FOREIGN KEY (`job_id`) REFERENCES `jobs` (`id`);
ALTER TABLE `book_files` ADD CONSTRAINT `FK_users_TO_book_files_1` FOREIGN KEY (`approved_by`) REFERENCES `users` (`id`);
ALTER TABLE `export_logs` ADD CONSTRAINT `FK_book_files_TO_export_logs_1` FOREIGN KEY (`book_file_id`) REFERENCES `book_files` (`id`);
ALTER TABLE `export_logs` ADD CONSTRAINT `FK_users_TO_export_logs_1` FOREIGN KEY (`exported_by`) REFERENCES `users` (`id`);
ALTER TABLE `notification_logs` ADD CONSTRAINT `FK_users_TO_notification_logs_1` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
ALTER TABLE `notification_logs` ADD CONSTRAINT `FK_books_TO_notification_logs_1` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`);
