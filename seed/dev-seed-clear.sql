-- dev-seed.sql이 넣은 예시 데이터만 지운다 (인수 조건: 한 명령으로 예시 데이터만 삭제, #53)
--
-- 고르는 기준
--   - 사업·조직 단위·영역·문서 종류: 시드와 코드와 이름이 둘 다 같은 행만.
--     운영 측이 이름을 실제 값으로 바꿨다면 실제 데이터로 보고 남긴다
--   - 사용자: 시드가 넣은 example.com 이메일 목록에 있는 사람만
--   - 그 사용자에게만 딸린 가입 신청·역할·담당 영역·멱등 키는 함께 지운다
--
-- 지우지 않는 것
--   시연 중에 만든 과정·할 일·문서·감사 로그 등이 위 행을 가리키면 외래키가 삭제를 막는다.
--   전체가 한 트랜잭션이라 그때는 아무것도 지워지지 않는다(일부만 지워진 상태가 남지 않는다).
--   그런 데이터까지 지우는 규칙은 아직 정하지 않았다(#53)

BEGIN;

CREATE TEMP TABLE seed_users ON COMMIT DROP AS
SELECT id FROM users
WHERE email IN (
    'admin01@example.com', 'lead01@example.com', 'lead02@example.com', 'lead03@example.com',
    'viewer01@example.com',
    'user01@example.com', 'user02@example.com', 'user03@example.com', 'user04@example.com',
    'user05@example.com', 'user06@example.com', 'user07@example.com', 'user08@example.com',
    'user09@example.com', 'user10@example.com', 'user11@example.com', 'user12@example.com',
    'user13@example.com', 'user14@example.com',
    'new01@example.com', 'new02@example.com');

CREATE TEMP TABLE seed_businesses ON COMMIT DROP AS
SELECT id FROM businesses
WHERE (code, name) IN (VALUES ('BIZ1', '사업 1'), ('BIZ2', '사업 2'));

-- 사용자에게만 딸린 행 먼저. 사용자 행이 이것들보다 늦게 지워져야 외래키에 걸리지 않는다
DELETE FROM signup_applications WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM idempotency_keys    WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM user_roles          WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM user_areas          WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM users               WHERE id      IN (SELECT id FROM seed_users);

-- 분류는 시드 사업 아래에 있는 것만
DELETE FROM document_types
WHERE business_id IN (SELECT id FROM seed_businesses)
  AND (code, name) IN (VALUES ('DT1', '지침'), ('DT2', '서식'), ('DT3', '안내문'));
DELETE FROM areas
WHERE business_id IN (SELECT id FROM seed_businesses)
  AND (code, name) IN (VALUES ('area1', '영역 1'), ('area2', '영역 2'), ('area3', '영역 3'), ('area4', '영역 4'));
DELETE FROM org_units
WHERE business_id IN (SELECT id FROM seed_businesses)
  AND (code, name) IN (VALUES ('ORG1', '조직 단위 1'), ('ORG2', '조직 단위 2'), ('ORG3', '조직 단위 3'),
                              ('ORG4', '조직 단위 4 (종료)'), ('ORG5', '조직 단위 5'));
-- 사업 아래에 실제 분류가 남아 있으면 여기서 외래키가 막는다
DELETE FROM businesses WHERE id IN (SELECT id FROM seed_businesses);

COMMIT;
