-- IT Lab AX 포털 개발용 시드 데이터
-- 운영팀이 준 더미 CSV(businesses, org_units, areas, users, user_roles)를 옮긴 것.
-- 실제 운영 데이터가 아니며 개발·시연 환경에서만 사용한다.
--
-- 전제
--   - V1__init.sql, V2__signup_application.sql이 적용된 빈 DB
--   - 조직·영역의 사업 배정 정보가 원본에 없어 전부 '사업 1' 로 넣었다 (운영팀 확인 필요)
--   - businesses/org_units의 code는 원본에 없어 생성했다
--   - areas.delegation_enabled는 대응 컬럼이 없어 넣지 않았다
--   - 담당자(ASSIGNEE) 역할 범위는 users.csv의 소속 조직을 사용했다
--   - 대기자의 소속 조직은 원본 CSV에 비어 있으나, 사전등록이 소속을 들고 있다는
--     전제로 채웠다. 최초 로그인의 가입 신청 자동 생성이 이 값을 복사한다

BEGIN;

-- =========================================================
-- 1. 사업
-- =========================================================
INSERT INTO businesses (code, name, display_order, active) VALUES
                                                               ('BIZ1', '사업 1', 1, true),
                                                               ('BIZ2', '사업 2', 2, true);

-- =========================================================
-- 2. 조직 단위
--    is_public = 원본 CSV의 public 컬럼.
--    운영이 끝나 모든 리더에게 공개되는 조직을 뜻한다.
-- =========================================================
INSERT INTO org_units (business_id, code, name, display_order, active, is_public) VALUES
                                                                                      ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'ORG1', '조직 단위 1',        1, true,  false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'ORG2', '조직 단위 2',        2, true,  false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'ORG3', '조직 단위 3',        3, true,  false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'ORG4', '조직 단위 4 (종료)', 4, true,  true),
                                                                                      ((SELECT id FROM businesses WHERE code = 'BIZ2'), 'ORG5', '조직 단위 5', 5, true, false);

-- =========================================================
-- 3. 영역
--    allow_cross_area_read = 원본 CSV의 can_view_other_areas
-- =========================================================
INSERT INTO areas (business_id, code, name, display_order, active, allow_cross_area_read) VALUES
                                                                                              ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'area1', '영역 1', 1, true, true),
                                                                                              ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'area2', '영역 2', 2, true, true),
                                                                                              ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'area3', '영역 3', 3, true, false),
                                                                                              ((SELECT id FROM businesses WHERE code = 'BIZ2'), 'area4', '영역 4', 4, true, false);

-- =========================================================
-- 4. 사용자
--    provider_id에 이메일을 넣는다. 로그인이 (provider, provider_id)로 사람을 찾는다.
--    활성 -> ACTIVE, 비활성 -> INACTIVE, 승인 대기 -> PENDING
--    PENDING의 org_unit_id는 사전등록이 알려준 소속이고, 승인이 그 값을 확정한다.
-- =========================================================
INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
SELECT v.name,
       v.email,
       'TEST',
       v.email,
       v.status,
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('여도담', 'admin01@example.com',  'ACTIVE',   NULL),
          ('엄하늘', 'lead01@example.com',   'ACTIVE',   'ORG1'),
          ('안새봄', 'lead02@example.com',   'ACTIVE',   'ORG2'),
          ('신보람', 'lead03@example.com',   'ACTIVE',   'ORG3'),
          ('손지안', 'viewer01@example.com', 'ACTIVE',   NULL),
          ('강가온', 'user01@example.com',   'ACTIVE',   'ORG1'),
          ('고나래', 'user02@example.com',   'ACTIVE',   'ORG1'),
          ('구다온', 'user03@example.com',   'ACTIVE',   'ORG2'),
          ('권라온', 'user04@example.com',   'ACTIVE',   'ORG2'),
          ('남마루', 'user05@example.com',   'ACTIVE',   'ORG3'),
          ('노바다', 'user06@example.com',   'ACTIVE',   'ORG3'),
          ('도사랑', 'user07@example.com',   'ACTIVE',   'ORG1'),
          ('류아라', 'user08@example.com',   'ACTIVE',   'ORG2'),
          ('문자람', 'user09@example.com',   'ACTIVE',   'ORG1'),
          ('민차오', 'user10@example.com',   'ACTIVE',   'ORG2'),
          ('배하람', 'user11@example.com',   'ACTIVE',   'ORG3'),
          ('변누리', 'user12@example.com',   'ACTIVE',   'ORG3'),
          ('서이든', 'user13@example.com',   'ACTIVE',   'ORG1'),
          ('손지안', 'user14@example.com',   'INACTIVE', 'ORG2'),
          ('서이든', 'new01@example.com',    'PENDING',  'ORG1'),
          ('배하람', 'new02@example.com',    'PENDING',  'ORG2')
     ) AS v(name, email, status, org_code);

-- =========================================================
-- 5. 담당 영역
--    원본의 '영역 1;영역 3' 은 두 줄로 나눈다.
--    대기자도 사전등록 시점에 영역이 정해져 있다. 승인이 그 배정을 확정한다.
-- =========================================================
INSERT INTO user_areas (user_id, area_id)
SELECT (SELECT id FROM users WHERE email = v.email),
       (SELECT id FROM areas WHERE code = v.area_code)
FROM (VALUES
          ('user01@example.com', 'area1'),
          ('user02@example.com', 'area1'),
          ('user03@example.com', 'area1'),
          ('user04@example.com', 'area1'),
          ('user05@example.com', 'area1'),
          ('user06@example.com', 'area1'),
          ('user07@example.com', 'area2'),
          ('user08@example.com', 'area2'),
          ('user09@example.com', 'area3'),
          ('user10@example.com', 'area3'),
          ('user11@example.com', 'area3'),
          ('user12@example.com', 'area3'),
          ('user13@example.com', 'area1'),
          ('user13@example.com', 'area3'),
          ('user14@example.com', 'area1'),
          ('new01@example.com',  'area1'),
          ('new02@example.com',  'area2')
     ) AS v(email, area_code);

-- =========================================================
-- 6. 역할
--    관리자 -> ADMIN/GLOBAL, 리더 -> LEADER/ORG_UNIT 또는 AREA,
--    열람 전용 -> VIEWER/GLOBAL, 담당자 -> ASSIGNEE/ORG_UNIT(소속 조직)
--    lead01은 조직 리더와 영역 리더를 함께 가진다 (복수 역할 사례)
--    new01, new02는 승인 대기라 역할이 없다
-- =========================================================
INSERT INTO user_roles (user_id, role, scope_type, scope_org_unit_id, scope_area_id)
SELECT (SELECT id FROM users WHERE email = v.email),
       v.role,
       v.scope_type,
       (SELECT id FROM org_units WHERE code = v.org_code),
       (SELECT id FROM areas WHERE code = v.area_code)
FROM (VALUES
          ('admin01@example.com',  'ADMIN',    'GLOBAL',   NULL,   NULL),
          ('lead01@example.com',   'LEADER',   'ORG_UNIT', 'ORG1', NULL),
          ('lead01@example.com',   'LEADER',   'AREA',     NULL,   'area2'),
          ('lead02@example.com',   'LEADER',   'ORG_UNIT', 'ORG2', NULL),
          ('lead03@example.com',   'LEADER',   'ORG_UNIT', 'ORG3', NULL),
          ('viewer01@example.com', 'VIEWER',   'GLOBAL',   NULL,   NULL),
          ('user01@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user02@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user03@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL),
          ('user04@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL),
          ('user05@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG3', NULL),
          ('user06@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG3', NULL),
          ('user07@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user08@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL),
          ('user09@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user10@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL),
          ('user11@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG3', NULL),
          ('user12@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG3', NULL),
          ('user13@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user14@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL)
     ) AS v(email, role, scope_type, org_code, area_code);

-- =========================================================
-- 7.가입 신청
--    new01은 신청 기록이 이미 있는 사람이다. 가입 상태 화면(AUTH08)을 바로 볼 수 있다.
--    new02는 기록이 없다. 최초 로그인에서 신청이 자동 생성되는 경로를 확인하는 용도다.
-- =========================================================
INSERT INTO signup_applications (user_id, status, org_unit_id)
SELECT (SELECT id FROM users WHERE email = v.email),
       'PENDING',
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('new01@example.com', 'ORG1')
     ) AS v(email, org_code);

-- =========================================================
-- 8. 문서 종류
-- =========================================================
INSERT INTO document_types (business_id, code, name, display_order, active) VALUES
                                                                                ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'DT1', '지침',   1, true),
                                                                                ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'DT2', '서식',   2, true),
                                                                                ((SELECT id FROM businesses WHERE code = 'BIZ1'), 'DT3', '안내문', 3, true);

COMMIT;

-- 확인용
--   SELECT status, count(*) FROM users GROUP BY status;
--   SELECT role, scope_type, count(*) FROM user_roles GROUP BY role, scope_type;
--   SELECT u.email, a.status FROM users u
--     LEFT JOIN signup_applications a ON a.user_id = u.id WHERE u.status = 'PENDING';