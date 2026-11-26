-- 역할을 2개로 줄임 (2026-11-24 팀 결정): 기관 담당자 한 명이 입력·검수·최종 승인을 모두 맡는다.
-- 관장(FINAL_REVIEWER)을 없애고, 이미 그 역할로 승인된 계정은 제작 담당자(PRODUCER)로 바꾼다.
-- 사람별 업무 배정(입력 봉사자·검수자 분리)은 이후 과제.
UPDATE users SET role = 'PRODUCER' WHERE role = 'FINAL_REVIEWER';

ALTER TABLE users MODIFY COLUMN role VARCHAR(30) NULL COMMENT 'PRODUCER|ADMIN. 미승인이면 null';
