-- LST01·LST02 접근 범위 테스트용 최소 데이터.
-- 사업을 둘로 나눠 "자기 사업만 보이는지" 를 확인할 수 있게 한다.

INSERT INTO businesses (code, name, display_order, active) VALUES
                                                               ('LBIZ1', '조회 테스트 사업 1', 1, true),
                                                               ('LBIZ2', '조회 테스트 사업 2', 2, true),
                                                               ('LBIZ3', '운영 종료 사업',     3, false);

INSERT INTO org_units (business_id, code, name, display_order, active, is_public) VALUES
                                                                                      ((SELECT id FROM businesses WHERE code = 'LBIZ1'), 'LORG1', '조회 조직 1',     1, true,  false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'LBIZ1'), 'LORG2', '조회 조직 2',     2, true,  true),
                                                                                      ((SELECT id FROM businesses WHERE code = 'LBIZ1'), 'LORG3', '종료된 조직',     3, false, false),
                                                                                      ((SELECT id FROM businesses WHERE code = 'LBIZ2'), 'LORG9', '다른 사업 조직',  9, true,  false);

INSERT INTO areas (business_id, code, name, display_order, active, allow_cross_area_read) VALUES
                                                                                              ((SELECT id FROM businesses WHERE code = 'LBIZ1'), 'LAREA1', '조회 영역 1',    1, true, true),
                                                                                              ((SELECT id FROM businesses WHERE code = 'LBIZ2'), 'LAREA9', '다른 사업 영역', 9, true, false);

INSERT INTO document_types (business_id, code, name, display_order, active) VALUES
    ((SELECT id FROM businesses WHERE code = 'LBIZ1'), 'LDT1', '조회 문서 종류', 1, true);

-- 관리자 / 사업1 조직 리더 / 역할도 소속도 없는 사람 / 승인 대기
INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
SELECT v.name, v.email, 'TEST', v.email, v.status,
       (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('조회관리자',   'l-admin@example.com',   'ACTIVE',  NULL),
          ('조회리더',     'l-lead@example.com',    'ACTIVE',  'LORG1'),
          ('조회역할없음', 'l-norole@example.com',  'ACTIVE',  NULL),
          ('조회대기자',   'l-pending@example.com', 'PENDING', NULL)
     ) AS v(name, email, status, org_code);

INSERT INTO user_roles (user_id, role, scope_type, scope_org_unit_id, scope_area_id)
SELECT (SELECT id FROM users WHERE email = v.email), v.role, v.scope_type,
       (SELECT id FROM org_units WHERE code = v.org_code), NULL
FROM (VALUES
          ('l-admin@example.com', 'ADMIN',  'GLOBAL',   NULL),
          ('l-lead@example.com',  'LEADER', 'ORG_UNIT', 'LORG1')
     ) AS v(email, role, scope_type, org_code);