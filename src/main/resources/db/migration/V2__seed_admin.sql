-- 첫 관리자(ADMIN) 계정. 값은 app.admin-seed.* (운영은 .env의 ADMIN_*) → Flyway placeholder
-- 값 형식은 시작할 때 AdminSeedProperties가 먼저 검사한다 (BCrypt 해시 형식, 따옴표 금지 등)
INSERT INTO users (name, email, approval_status, role, processed_at, terms_agreed_at)
VALUES ('${adminName}', LOWER(TRIM('${adminEmail}')), 'APPROVED', 'ADMIN', NOW(), NOW());

INSERT INTO local_credentials (user_id, login_id, password_hash)
VALUES (LAST_INSERT_ID(), '${adminLoginId}', '${adminPasswordHash}');
