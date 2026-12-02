-- 앱이 사진마다 만든 고유 ID (2026-12-02). 업로드 응답을 못 받고 다시 보낼 때 같은 사진을 두 번 저장하지 않으려고.
-- 같은 사람(uploaded_by)의 같은 ID는 한 번만. 보내지 않으면 NULL (UNIQUE에 걸리지 않음)
ALTER TABLE page_images
    ADD COLUMN client_ref VARCHAR(64) NULL AFTER capture_mode,
    ADD UNIQUE KEY uk_page_images_client_ref (uploaded_by, client_ref);
