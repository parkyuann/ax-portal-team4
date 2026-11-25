-- 읽기 전용 계정. 조회는 되고 쓰기 요청은 필터에서 막는다
ALTER TABLE users ADD COLUMN read_only boolean NOT NULL DEFAULT false;
