-- 성능 측정 집계 (읽기만 함). report.sh가 앞에 SET @book = <책 id>; 를 붙여 실행한다.
-- DB 시각은 UTC → 보여 줄 때만 +9시간(서울). 시각 컬럼이 초 단위라 결과도 초 단위.
-- 대기 = 작업 등록 → 워커가 처음 가져감, 처리 = 성공한 시도의 시작 → 끝 (job_attempts)

-- ① 대상 책
SELECT b.id AS `책`, b.title AS `제목`, b.status AS `상태`,
       (SELECT COUNT(*) FROM pages p WHERE p.book_id = b.id) AS `페이지`
FROM books b
WHERE b.id = @book;

-- ② 작업 종류별 대기·처리 시간 (초). 5초이내 = 등록 후 5초 안에 워커가 가져간 비율
--    여러 장을 한꺼번에 올리면 줄을 서므로 대기가 길어지는 게 정상 (워커가 종류마다 1개씩, 한 장씩 처리)
SELECT j.type AS `작업`,
       COUNT(*) AS `전체`,
       SUM(j.status = 'DONE') AS `완료`,
       SUM(j.status = 'FAILED') AS `실패`,
       SUM(j.status IN ('PENDING', 'RUNNING')) AS `남음`,
       SUM(j.status = 'CANCELED') AS `취소`,
       ROUND(AVG(TIMESTAMPDIFF(SECOND, j.created_at, j.started_at)), 1) AS `평균대기`,
       MAX(TIMESTAMPDIFF(SECOND, j.created_at, j.started_at)) AS `최대대기`,
       ROUND(100 * AVG(TIMESTAMPDIFF(SECOND, j.created_at, j.started_at) <= 5), 1) AS `5초이내%`,
       ROUND(AVG(TIMESTAMPDIFF(SECOND, a.started_at, a.finished_at)), 1) AS `평균처리`,
       MIN(TIMESTAMPDIFF(SECOND, a.started_at, a.finished_at)) AS `최소처리`,
       MAX(TIMESTAMPDIFF(SECOND, a.started_at, a.finished_at)) AS `최대처리`,
       SUM(j.attempts > 1) AS `재시도`
FROM jobs j
LEFT JOIN job_attempts a ON a.job_id = j.id AND a.result = 'SUCCESS'
WHERE j.book_id = @book
GROUP BY j.type
ORDER BY FIELD(j.type, 'OCR', 'PROOFREAD', 'METADATA', 'HWP_EXPORT');

-- ③ 쪽당 처리 시간: 현재 사진 업로드 → OCR 완료 → 교열 완료 (초)
--    교열건너뜀 = 교열이 반복 실패해 OCR 결과를 그대로 넘긴 쪽 (교열 완료 시간 통계에서 빠짐)
WITH per_page AS (
    SELECT p.id, p.proof_skipped, i.created_at AS uploaded,
           MAX(CASE WHEN j.type = 'OCR' THEN j.finished_at END) AS ocr_done,
           MAX(CASE WHEN j.type = 'PROOFREAD' THEN j.finished_at END) AS proof_done
    FROM pages p
    JOIN page_images i ON i.id = p.current_image_id
    LEFT JOIN jobs j ON j.page_id = p.id AND j.image_id = p.current_image_id AND j.status = 'DONE'
    WHERE p.book_id = @book
    GROUP BY p.id, p.proof_skipped, i.created_at
), ranked AS (
    SELECT TIMESTAMPDIFF(SECOND, uploaded, proof_done) AS s,
           ROW_NUMBER() OVER (ORDER BY TIMESTAMPDIFF(SECOND, uploaded, proof_done)) AS rn,
           COUNT(*) OVER () AS n
    FROM per_page
    WHERE proof_done IS NOT NULL
)
SELECT (SELECT COUNT(*) FROM per_page) AS `쪽`,
       (SELECT COUNT(proof_done) FROM per_page) AS `교열완료`,
       (SELECT SUM(proof_skipped) FROM per_page) AS `교열건너뜀`,
       (SELECT ROUND(AVG(TIMESTAMPDIFF(SECOND, uploaded, ocr_done)), 1) FROM per_page) AS `평균_업로드→OCR`,
       (SELECT ROUND(AVG(s), 1) FROM ranked) AS `평균_업로드→교열`,
       (SELECT MIN(s) FROM ranked WHERE rn >= CEIL(n * 0.5)) AS `중앙값`,
       (SELECT MIN(s) FROM ranked WHERE rn >= CEIL(n * 0.95)) AS `p95`,
       (SELECT MAX(s) FROM ranked) AS `최대`;

-- ④ 책 한 권 전체: 첫 업로드 → 마지막 교열 완료, 분당 처리 쪽수
WITH per_page AS (
    SELECT i.created_at AS uploaded,
           MAX(j.finished_at) AS proof_done
    FROM pages p
    JOIN page_images i ON i.id = p.current_image_id
    LEFT JOIN jobs j ON j.page_id = p.id AND j.image_id = p.current_image_id
                    AND j.type = 'PROOFREAD' AND j.status = 'DONE'
    WHERE p.book_id = @book
    GROUP BY p.id, i.created_at
), span AS (
    SELECT MIN(uploaded) AS first_up, MAX(uploaded) AS last_up,
           MAX(proof_done) AS last_done, COUNT(proof_done) AS done
    FROM per_page
)
SELECT DATE_FORMAT(first_up + INTERVAL 9 HOUR, '%m-%d %H:%i:%s') AS `첫업로드`,
       DATE_FORMAT(last_up + INTERVAL 9 HOUR, '%m-%d %H:%i:%s') AS `마지막업로드`,
       DATE_FORMAT(last_done + INTERVAL 9 HOUR, '%m-%d %H:%i:%s') AS `마지막교열완료`,
       SEC_TO_TIME(TIMESTAMPDIFF(SECOND, first_up, last_up)) AS `업로드에_걸린시간`,
       SEC_TO_TIME(TIMESTAMPDIFF(SECOND, first_up, last_done)) AS `전체_걸린시간`,
       ROUND(done * 60 / NULLIF(TIMESTAMPDIFF(SECOND, first_up, last_done), 0), 2) AS `분당_처리쪽수`
FROM span;

-- ⑤ 시도 이력 (작업 유실·재시도 확인). TIMEOUT = 하트비트가 끊겨 스케줄러가 되돌린 시도
SELECT j.type AS `작업`, COALESCE(a.result, '진행 중') AS `시도결과`, COUNT(*) AS `시도수`
FROM job_attempts a
JOIN jobs j ON j.id = a.job_id
WHERE j.book_id = @book
GROUP BY j.type, a.result
ORDER BY FIELD(j.type, 'OCR', 'PROOFREAD', 'METADATA', 'HWP_EXPORT'), a.result;

-- ⑥ 살펴볼 작업 (실패·재시도·아직 남은 것, 최대 30개). 비어 있으면 문제없음
SELECT j.id AS `작업id`, j.type AS `작업`, p.seq AS `순번`, j.status AS `상태`,
       CONCAT(j.attempts, '/', j.max_attempts) AS `시도`,
       DATE_FORMAT(j.created_at + INTERVAL 9 HOUR, '%H:%i:%s') AS `등록`,
       LEFT(REPLACE(j.last_error, '\n', ' '), 80) AS `마지막오류`
FROM jobs j
LEFT JOIN pages p ON p.id = j.page_id
WHERE j.book_id = @book
  AND (j.status IN ('FAILED', 'PENDING', 'RUNNING') OR j.attempts > 1)
ORDER BY j.id
LIMIT 30;
