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

-- 관리자 / 조직1 리더 / 조직2 리더 / 영역1 리더 / 대기자 넷 / 이미 승인된 사용자
-- 대기자의 조직은 사전등록이 알려준 값이다. 승인이 그 값을 확정한다
INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
SELECT v.name, v.email, 'TEST', v.email, v.status,
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('테스트관리자',   't-admin@example.com',    'ACTIVE',  NULL),
          ('테스트리더1',   't-lead1@example.com',    'ACTIVE',  'TORG1'),
          ('테스트리더2',   't-lead2@example.com',    'ACTIVE',  'TORG2'),
          ('테스트영역리더', 't-arealead@example.com', 'ACTIVE',  'TORG1'),
          ('테스트대기1',   't-pending1@example.com', 'PENDING', 'TORG1'),
          ('테스트대기2',   't-pending2@example.com', 'PENDING', 'TORG2'),
          ('테스트대기3',   't-pending3@example.com', 'PENDING', 'TORG1'),
          ('테스트대기4',   't-pending4@example.com', 'PENDING', 'TORG1'),
          ('테스트거절1',   't-rejected@example.com', 'REJECTED', 'TORG1'),
          ('테스트활성1',   't-active@example.com',   'ACTIVE',  'TORG1')
     ) AS v(name, email, status, org_code);

-- 배정 영역. 대기자도 사전등록 시점에 영역이 정해져 있다.
--   t-pending1  TORG1 + TAREA1   영역 리더가 처리할 수 있는 신청
--   t-pending2  TORG2 + TAREA1   영역은 맞지만 조직이 달라 영역 리더가 못 한다
--   t-pending3  TORG1 + TAREA1   신청 행이 없어 로그인 자동 생성을 검증한다
--   t-pending4  TORG1 + TAREA2   조직은 맞지만 영역이 달라 영역 리더가 못 한다
--   t-rejected  TORG1 + TAREA1   거절된 사람. 재신청 검증에 쓴다
INSERT INTO user_areas (user_id, area_id)
SELECT (SELECT id FROM users WHERE email = v.email),
       (SELECT id FROM areas WHERE code = v.area_code)
FROM (VALUES
          ('t-pending1@example.com', 'TAREA1'),
          ('t-pending2@example.com', 'TAREA1'),
          ('t-pending3@example.com', 'TAREA1'),
          ('t-pending4@example.com', 'TAREA2'),
          ('t-rejected@example.com',  'TAREA1'),
          ('t-active@example.com',   'TAREA1')
     ) AS v(email, area_code);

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

-- 대기자 셋의 신청. t-pending3은 일부러 넣지 않는다.
-- t-active는 이미 승인됐지만 신청 행이 PENDING으로 남는다(현재 구현).
-- 중복 승인 테스트에 쓴다.
INSERT INTO signup_applications (user_id, status, org_unit_id)
SELECT (SELECT id FROM users WHERE email = v.email), 'PENDING',
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('t-pending1@example.com', 'TORG1'),
          ('t-pending2@example.com', 'TORG2'),
          ('t-pending4@example.com', 'TORG1'),
          ('t-active@example.com',   'TORG1')
     ) AS v(email, org_code);

-- 거절된 신청. 재신청(AUTH10) 검증에 쓴다.
-- 대기 중 신청은 사람당 하나라는 부분 유니크 인덱스가 있어 REJECTED 는 따로 넣는다
INSERT INTO signup_applications
(user_id, status, org_unit_id, reviewed_at, reviewed_by, rejection_reason)
SELECT (SELECT id FROM users WHERE email = 't-rejected@example.com'),
       'REJECTED',
       (SELECT id FROM org_units WHERE code = 'TORG1'),
       now(),
       (SELECT id FROM users WHERE email = 't-lead1@example.com'),
       '확인되지 않은 신청입니다';