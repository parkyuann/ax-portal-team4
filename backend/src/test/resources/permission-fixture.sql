-- 권한 테스트용 최소 데이터. 개발 시드(seed/dev-seed.sql)와 분리한다.
-- 운영팀 시드가 바뀌어도 이 테스트가 깨지지 않게 하려는 목적이다.

INSERT INTO businesses (code, name, display_order, active) VALUES
    ('TBIZ', '테스트 사업', 1, true);

INSERT INTO org_units (business_id, code, name, display_order, active, is_public) VALUES
                                                                                      ((SELECT id FROM businesses WHERE code = 'TBIZ'), 'TORG1', '테스트 조직 1', 1, true, false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'TBIZ'), 'TORG2', '테스트 조직 2', 2, true, false);

INSERT INTO areas (business_id, code, name, display_order, active, allow_cross_area_read) VALUES
                                                                                              ((SELECT id FROM businesses WHERE code = 'TBIZ'), 'TAREA1', '테스트 영역 1', 1, true, false),
                                                                                              ((SELECT id FROM businesses WHERE code = 'TBIZ'), 'TAREA2', '테스트 영역 2', 2, true, false);

-- 관리자 / 조직1 리더 / 조직2 리더 / 영역1 리더 / 대기자 둘 / 이미 승인된 사용자
INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
SELECT v.name, v.email, 'TEST', v.email, v.status,
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('테스트관리자',   't-admin@example.com',    'ACTIVE',  NULL),
          ('테스트리더일',   't-lead1@example.com',    'ACTIVE',  'TORG1'),
          ('테스트리더이',   't-lead2@example.com',    'ACTIVE',  'TORG2'),
          ('테스트영역리더', 't-arealead@example.com', 'ACTIVE',  'TORG1'),
          ('테스트대기일',   't-pending1@example.com', 'PENDING', NULL),
          ('테스트대기이',   't-pending2@example.com', 'PENDING', NULL),
          ('테스트활성일',   't-active@example.com',   'ACTIVE',  'TORG1')
     ) AS v(name, email, status, org_code);

INSERT INTO user_roles (user_id, role, scope_type, scope_org_unit_id, scope_area_id)
SELECT (SELECT id FROM users WHERE email = v.email), v.role, v.scope_type,
       (SELECT id FROM org_units WHERE code = v.org_code),
       (SELECT id FROM areas WHERE code = v.area_code)
FROM (VALUES
          ('t-admin@example.com',    'ADMIN',    'GLOBAL',   NULL,    NULL),
          ('t-lead1@example.com',    'LEADER',   'ORG_UNIT', 'TORG1', NULL),
          ('t-lead2@example.com',    'LEADER',   'ORG_UNIT', 'TORG2', NULL),
          ('t-arealead@example.com', 'LEADER',   'AREA',     NULL,    'TAREA1'),
          ('t-active@example.com',   'ASSIGNEE', 'ORG_UNIT', 'TORG1', NULL)
     ) AS v(email, role, scope_type, org_code, area_code);

-- 대기자 둘의 신청.
-- t-active 는 이미 승인됐지만 신청 행이 PENDING 으로 남는다(현재 구현).
-- 중복 승인 테스트에 쓴다.
INSERT INTO signup_applications (user_id, status, org_unit_id)
SELECT (SELECT id FROM users WHERE email = v.email), 'PENDING',
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('t-pending1@example.com', 'TORG1'),
          ('t-pending2@example.com', 'TORG2'),
          ('t-active@example.com',   'TORG1')
     ) AS v(email, org_code);