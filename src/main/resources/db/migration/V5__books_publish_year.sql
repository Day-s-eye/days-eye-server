-- 책의 출판 연도 (2026-12-02). 책 추가 화면에서 도서 검색(국립중앙도서관) 결과로 채우고 사람이 확인·수정한다.
-- 범위(1000~2100)는 API 입력 검사에서 확인한다. 기존 책은 NULL
ALTER TABLE books ADD COLUMN publish_year INT NULL AFTER isbn;
