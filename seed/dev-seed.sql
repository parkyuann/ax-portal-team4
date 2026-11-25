-- IT Lab AX 포털 개발용 시드 데이터
-- 운영팀이 준 더미 CSV를 옮긴 것.
-- 실제 운영 데이터가 아니며 개발·시연 환경에서만 사용한다.
--
-- 전제
--   - V1__init.sql ~ V5(문서 색인, tasks.base_type, DOC06 교체)까지 적용된 빈 DB
--   - 조직·영역의 사업 배정 정보가 원본에 없어 전부 '사업 1' 로 넣었다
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
          ('열람 리더',   'viewlead01@example.com', 'ACTIVE', NULL),
          ('열람 담당자', 'viewuser01@example.com', 'ACTIVE', 'ORG1'),
          ('서이든', 'new01@example.com',    'PENDING',  'ORG1'),
          ('배하람', 'new02@example.com',    'PENDING',  'ORG2')
     ) AS v(name, email, status, org_code);

-- 열람용 데모 계정은 조회만 되고 쓰기 요청은 막힌다
UPDATE users SET read_only = true
WHERE email IN ('viewlead01@example.com', 'viewuser01@example.com');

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
          ('viewuser01@example.com', 'area1'),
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
          ('viewuser01@example.com', 'ASSIGNEE', 'ORG_UNIT', 'ORG1', NULL),
          ('user14@example.com',   'ASSIGNEE', 'ORG_UNIT', 'ORG2', NULL)
     ) AS v(email, role, scope_type, org_code, area_code);

-- 열람 리더는 모든 조직과 모든 영역의 리더 화면을 본다 (폐쇄 조직 포함)
INSERT INTO user_roles (user_id, role, scope_type, scope_org_unit_id, scope_area_id)
SELECT u.id, 'LEADER', 'ORG_UNIT', o.id, NULL
FROM users u CROSS JOIN org_units o
WHERE u.email = 'viewlead01@example.com';

INSERT INTO user_roles (user_id, role, scope_type, scope_org_unit_id, scope_area_id)
SELECT u.id, 'LEADER', 'AREA', NULL, a.id
FROM users u CROSS JOIN areas a
WHERE u.email = 'viewlead01@example.com';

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
--    운영팀 documents.csv의 doc_type(안내서, 규정, 업무 안내, 외부 링크)에 맞춘다.
--    사업마다 같은 종류를 둔다 (document_types 는 사업 소속).
-- =========================================================
INSERT INTO document_types (business_id, code, name, display_order, active)
SELECT b.id, v.code, v.name, v.ord, true
FROM businesses b
         CROSS JOIN (VALUES
                         ('DT1', '안내서',    1),
                         ('DT2', '규정',      2),
                         ('DT3', '업무 안내', 3),
                         ('DT4', '외부 링크', 4)
) AS v(code, name, ord);

-- =========================================================
-- 9. 문서 (운영팀 documents.csv)
--    business 가 비어 있는 행은 두 사업 모두에 넣는다. 사업 1·2 문서는 파일을 따로 둔다(경로가 다르다).
--    FILE: storage_path 는 저장 폴더(UPLOAD_DIR) 기준 상대 경로다. 같은 경로에 PDF가 있어야 한다.
--          seed/load.sh 가 seed/documents/ 의 PDF를 이 경로로 복사한다. 크기·해시·쪽수는 그 PDF의 실제 값이다.
--          index_status 는 QUEUED 이고 색인 스케줄러가 NLP에 요청한다.
--    LINK: 색인 대상이 아니라 index_status 를 NONE 으로 둔다 (V3 ck_documents_link_not_indexed).
-- =========================================================
INSERT INTO documents (business_id, title, document_type_id, effective_date, source_type, url,
                       storage_path, file_name, file_size, page_count, file_hash, index_status, created_by)
SELECT b.id, v.title,
       (SELECT dt.id FROM document_types dt WHERE dt.business_id = b.id AND dt.name = v.type_name),
       v.eff, v.source_type, v.url, v.storage_path, v.file_name, v.file_size, v.page_count, v.file_hash,
       CASE v.source_type WHEN 'LINK' THEN 'NONE' ELSE 'QUEUED' END,
       (SELECT id FROM users WHERE email = 'admin01@example.com')
FROM (VALUES
          ('BIZ1', '사내 생활 안내서 (예시)', '안내서', '2026-09-01'::date, 'FILE', NULL::text, 'seed/BIZ1/life-guide.pdf', '사내생활안내서_예시.pdf', 100176::bigint, 6, 'ceb602c513bba1ae3779222cc0e7299c9cf6183ec496088c0b824ec6ce765955'),
          ('BIZ2', '사내 생활 안내서 (예시)', '안내서', '2026-09-01'::date, 'FILE', NULL::text, 'seed/BIZ2/life-guide.pdf', '사내생활안내서_예시.pdf', 100176::bigint, 6, 'ceb602c513bba1ae3779222cc0e7299c9cf6183ec496088c0b824ec6ce765955'),
          ('BIZ1', '출장 및 경비 처리 기준 (예시)', '규정', '2026-07-01'::date, 'FILE', NULL::text, 'seed/BIZ1/travel-expense.pdf', '출장경비기준_예시.pdf', 68282::bigint, 3, 'e12792df13c3c9ca14fc2d8d236c8bb042396ab01f78480023d11e7acd63c283'),
          ('BIZ2', '출장 및 경비 처리 기준 (예시)', '규정', '2026-07-01'::date, 'FILE', NULL::text, 'seed/BIZ2/travel-expense.pdf', '출장경비기준_예시.pdf', 68282::bigint, 3, 'e12792df13c3c9ca14fc2d8d236c8bb042396ab01f78480023d11e7acd63c283'),
          ('BIZ1', '정보 보안 수칙 (예시)', '규정', '2026-03-01'::date, 'FILE', NULL::text, 'seed/BIZ1/security.pdf', '정보보안수칙_예시.pdf', 70823::bigint, 3, 'be1354fb162fc786e0449daf41c9eb3cc1d89aa671e8f3d374c78324dd92f5ea'),
          ('BIZ2', '정보 보안 수칙 (예시)', '규정', '2026-03-01'::date, 'FILE', NULL::text, 'seed/BIZ2/security.pdf', '정보보안수칙_예시.pdf', 70823::bigint, 3, 'be1354fb162fc786e0449daf41c9eb3cc1d89aa671e8f3d374c78324dd92f5ea'),
          ('BIZ1', '운영 업무 안내서 (예시)', '업무 안내', '2026-10-01'::date, 'FILE', NULL::text, 'seed/BIZ1/ops-guide.pdf', '운영업무안내서_예시.pdf', 78086::bigint, 4, 'a1cc10d4883693d779e6f622d3c33220c72d2bb077044e6a9f439e69c8cbc483'),
          ('BIZ2', '운영 업무 안내서 (예시)', '업무 안내', '2026-10-01'::date, 'FILE', NULL::text, 'seed/BIZ2/ops-guide.pdf', '운영업무안내서_예시.pdf', 78086::bigint, 4, 'a1cc10d4883693d779e6f622d3c33220c72d2bb077044e6a9f439e69c8cbc483'),
          ('BIZ1', '외부 참고 링크 (예시)', '외부 링크', '2026-10-01'::date, 'LINK', 'https://example.com/guide', NULL::text, NULL::text, NULL::bigint, NULL::int, NULL::text)
     ) AS v(biz, title, type_name, eff, source_type, url, storage_path, file_name, file_size, page_count, file_hash)
         JOIN businesses b ON b.code = v.biz;

-- =========================================================
-- 10. 공휴일 (운영팀 holidays.csv). source 수동은 MANUAL(회사 휴무일)로 넣는다.
--     할 일 마감 계산이 이 표를 보므로 할 일보다 먼저 넣는다.
--     공휴일 API 갱신이 먼저 돌아 같은 행이 있을 수 있어 ON CONFLICT DO NOTHING 으로 넣는다.
-- =========================================================
INSERT INTO holidays (holiday_date, name, source) VALUES
                                                      ('2026-01-01'::date, '신정', 'API'),
                                                      ('2026-02-16'::date, '설날 연휴', 'API'),
                                                      ('2026-02-17'::date, '설날', 'API'),
                                                      ('2026-02-18'::date, '설날 연휴', 'API'),
                                                      ('2026-03-01'::date, '삼일절', 'API'),
                                                      ('2026-03-02'::date, '대체공휴일(삼일절)', 'API'),
                                                      ('2026-05-05'::date, '어린이날', 'API'),
                                                      ('2026-05-24'::date, '부처님오신날', 'API'),
                                                      ('2026-05-25'::date, '대체공휴일(부처님오신날)', 'API'),
                                                      ('2026-06-03'::date, '전국동시지방선거', 'API'),
                                                      ('2026-06-06'::date, '현충일', 'API'),
                                                      ('2026-08-15'::date, '광복절', 'API'),
                                                      ('2026-08-17'::date, '대체공휴일(광복절)', 'API'),
                                                      ('2026-09-24'::date, '추석 연휴', 'API'),
                                                      ('2026-09-25'::date, '추석', 'API'),
                                                      ('2026-09-26'::date, '추석 연휴', 'API'),
                                                      ('2026-10-03'::date, '개천절', 'API'),
                                                      ('2026-10-05'::date, '대체공휴일(개천절)', 'API'),
                                                      ('2026-10-09'::date, '한글날', 'API'),
                                                      ('2026-12-25'::date, '성탄절', 'API'),
                                                      ('2027-01-01'::date, '신정', 'API'),
                                                      ('2027-02-05'::date, '설날 연휴', 'API'),
                                                      ('2027-02-06'::date, '설날', 'API'),
                                                      ('2027-02-07'::date, '설날 연휴', 'API'),
                                                      ('2027-02-08'::date, '대체공휴일(설날)', 'API'),
                                                      ('2027-03-01'::date, '삼일절', 'API'),
                                                      ('2027-04-02'::date, '회사 휴무일(예시)', 'MANUAL'),
                                                      ('2027-05-05'::date, '어린이날', 'API'),
                                                      ('2027-05-13'::date, '부처님오신날', 'API'),
                                                      ('2027-06-06'::date, '현충일', 'API'),
                                                      ('2027-08-15'::date, '광복절', 'API'),
                                                      ('2027-08-16'::date, '대체공휴일(광복절)', 'API'),
                                                      ('2027-09-14'::date, '추석 연휴', 'API'),
                                                      ('2027-09-15'::date, '추석', 'API'),
                                                      ('2027-09-16'::date, '추석 연휴', 'API'),
                                                      ('2027-10-03'::date, '개천절', 'API'),
                                                      ('2027-10-04'::date, '대체공휴일(개천절)', 'API'),
                                                      ('2027-10-09'::date, '한글날', 'API'),
                                                      ('2027-10-11'::date, '대체공휴일(한글날)', 'API'),
                                                      ('2027-12-25'::date, '성탄절', 'API'),
                                                      ('2027-12-27'::date, '대체공휴일(성탄절)', 'API')
    ON CONFLICT DO NOTHING;

-- =========================================================
-- 11. 과정 (운영팀 courses.csv). 외부 키는 사업 안에서만 유일하다.
--     담당자 중 비활성(user14)은 같은 조직·영역의 user04로 바꿨고, 없는 사용자(nobody)는 넣지 않고 비워 둔다.
--     C-0008~1 영역 3은 원본에서 비어 있다. 두 영역(C-0019~1 영역 1, C-0008~1 영역 3)이 미배정이다.
--     원본 조직·영역은 사업 구분 없이 쓰여 있어 사업 2 과정도 조직 1~4, 영역 1~3을 그대로 참조한다.
-- =========================================================
INSERT INTO courses (business_id, external_key, name, start_date, end_date, capacity, length_type, org_unit_id)
SELECT b.id, v.ext, v.name, v.s, v.e, v.cap, v.len, (SELECT id FROM org_units WHERE code = v.org_code)
FROM (VALUES
          ('C-0001~3', 'BIZ1', '예시 과정 A 3회차', '2026-06-15'::date, '2026-12-11'::date, 30, 'LONG', 'ORG1'),
          ('C-0002~5', 'BIZ1', '예시 과정 B 5회차', '2026-08-03'::date, '2027-01-29'::date, 25, 'LONG', 'ORG1'),
          ('C-0003~2', 'BIZ1', '예시 과정 C 2회차', '2026-09-21'::date, '2027-03-19'::date, 30, 'LONG', 'ORG2'),
          ('C-0004~1', 'BIZ2', '예시 과정 D 1회차', '2026-09-01'::date, '2026-11-13'::date, 20, 'SHORT', 'ORG2'),
          ('C-0005~2', 'BIZ2', '예시 과정 E 2회차', '2026-10-12'::date, '2026-12-23'::date, 20, 'SHORT', 'ORG2'),
          ('C-0006~4', 'BIZ1', '예시 과정 F 4회차', '2026-10-22'::date, '2027-01-15'::date, 25, 'SHORT', 'ORG3'),
          ('C-0007~1', 'BIZ1', '예시 과정 G 1회차', '2026-11-30'::date, '2027-05-28'::date, 30, 'LONG', 'ORG3'),
          ('C-0001~4', 'BIZ1', '예시 과정 A 4회차', '2026-12-14'::date, '2027-06-11'::date, 30, 'LONG', 'ORG1'),
          ('C-0008~1', 'BIZ2', '예시 과정 H 1회차', '2026-12-15'::date, '2027-02-20'::date, 25, 'SHORT', 'ORG2'),
          ('C-0009~3', 'BIZ2', '예시 과정 I 3회차', '2026-11-16'::date, '2027-01-22'::date, 20, 'SHORT', 'ORG1'),
          ('C-0010~1', 'BIZ1', '예시 과정 J 1회차', '2027-01-04'::date, '2027-06-25'::date, 40, 'SHORT', 'ORG3'),
          ('C-0011~2', 'BIZ1', '예시 과정 K 2회차', '2027-01-31'::date, '2027-07-30'::date, 30, 'LONG', 'ORG2'),
          ('C-0012~1', 'BIZ2', '예시 과정 L 1회차', '2027-02-08'::date, '2027-04-16'::date, 15, 'SHORT', 'ORG3'),
          ('C-0013~6', 'BIZ1', '예시 과정 M 6회차', '2027-03-02'::date, '2027-08-27'::date, 30, 'SHORT', 'ORG1'),
          ('C-0014~1', 'BIZ2', '예시 과정 N 1회차', '2027-03-15'::date, '2027-05-21'::date, 20, 'SHORT', 'ORG2'),
          ('C-0015~2', 'BIZ1', '예시 과정 O 2회차', '2027-04-05'::date, '2027-09-24'::date, 30, 'SHORT', 'ORG3'),
          ('C-0016~1', 'BIZ2', '예시 과정 P 1회차', '2027-05-17'::date, '2027-07-23'::date, 20, 'SHORT', 'ORG1'),
          ('C-0017~1', 'BIZ1', '예시 과정 Q 1회차', '2026-03-03'::date, '2026-08-28'::date, 30, 'SHORT', 'ORG4'),
          ('C-0018~2', 'BIZ2', '예시 과정 R 2회차', '2026-05-11'::date, '2026-07-17'::date, 20, 'SHORT', 'ORG4'),
          ('C-0019~1', 'BIZ2', '예시 과정 S 1회차', '2026-11-23'::date, '2027-01-29'::date, 20, 'SHORT', 'ORG3')
     ) AS v(ext, biz, name, s, e, cap, len, org_code)
         JOIN businesses b ON b.code = v.biz;

INSERT INTO course_assignees (course_id, area_id, user_id)
SELECT c.id, (SELECT id FROM areas WHERE code = v.area_code), (SELECT id FROM users WHERE email = v.email)
FROM (VALUES
          ('C-0001~3', 'BIZ1', 'area1', 'user01@example.com'),
          ('C-0001~3', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0001~3', 'BIZ1', 'area3', 'user09@example.com'),
          ('C-0002~5', 'BIZ1', 'area1', 'user02@example.com'),
          ('C-0002~5', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0002~5', 'BIZ1', 'area3', 'user09@example.com'),
          ('C-0003~2', 'BIZ1', 'area1', 'user03@example.com'),
          ('C-0003~2', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0003~2', 'BIZ1', 'area3', 'user10@example.com'),
          ('C-0004~1', 'BIZ2', 'area1', 'user04@example.com'),
          ('C-0004~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0004~1', 'BIZ2', 'area3', 'user10@example.com'),
          ('C-0005~2', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0005~2', 'BIZ2', 'area3', 'user10@example.com'),
          ('C-0006~4', 'BIZ1', 'area1', 'user05@example.com'),
          ('C-0006~4', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0006~4', 'BIZ1', 'area3', 'user11@example.com'),
          ('C-0007~1', 'BIZ1', 'area1', 'user06@example.com'),
          ('C-0007~1', 'BIZ1', 'area2', 'user08@example.com'),
          ('C-0007~1', 'BIZ1', 'area3', 'user11@example.com'),
          ('C-0007~1', 'BIZ1', 'area3', 'user12@example.com'),
          ('C-0001~4', 'BIZ1', 'area1', 'user01@example.com'),
          ('C-0001~4', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0001~4', 'BIZ1', 'area3', 'user09@example.com'),
          ('C-0008~1', 'BIZ2', 'area1', 'user03@example.com'),
          ('C-0008~1', 'BIZ2', 'area1', 'user04@example.com'),
          ('C-0008~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0009~3', 'BIZ2', 'area1', 'user13@example.com'),
          ('C-0009~3', 'BIZ2', 'area2', 'user07@example.com'),
          ('C-0009~3', 'BIZ2', 'area3', 'user13@example.com'),
          ('C-0010~1', 'BIZ1', 'area1', 'user05@example.com'),
          ('C-0010~1', 'BIZ1', 'area2', 'user08@example.com'),
          ('C-0010~1', 'BIZ1', 'area3', 'user12@example.com'),
          ('C-0011~2', 'BIZ1', 'area1', 'user04@example.com'),
          ('C-0011~2', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0011~2', 'BIZ1', 'area3', 'user10@example.com'),
          ('C-0012~1', 'BIZ2', 'area1', 'user06@example.com'),
          ('C-0012~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0012~1', 'BIZ2', 'area3', 'user11@example.com'),
          ('C-0013~6', 'BIZ1', 'area1', 'user02@example.com'),
          ('C-0013~6', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0013~6', 'BIZ1', 'area3', 'user09@example.com'),
          ('C-0014~1', 'BIZ2', 'area1', 'user03@example.com'),
          ('C-0014~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0014~1', 'BIZ2', 'area3', 'user10@example.com'),
          ('C-0015~2', 'BIZ1', 'area1', 'user06@example.com'),
          ('C-0015~2', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0015~2', 'BIZ1', 'area3', 'user12@example.com'),
          ('C-0016~1', 'BIZ2', 'area1', 'user01@example.com'),
          ('C-0016~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0016~1', 'BIZ2', 'area3', 'user09@example.com'),
          ('C-0017~1', 'BIZ1', 'area1', 'user02@example.com'),
          ('C-0017~1', 'BIZ1', 'area2', 'user07@example.com'),
          ('C-0017~1', 'BIZ1', 'area3', 'user09@example.com'),
          ('C-0018~2', 'BIZ2', 'area1', 'user04@example.com'),
          ('C-0018~2', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0018~2', 'BIZ2', 'area3', 'user10@example.com'),
          ('C-0019~1', 'BIZ2', 'area2', 'user08@example.com'),
          ('C-0019~1', 'BIZ2', 'area3', 'user11@example.com'),
          ('C-0005~2', 'BIZ2', 'area1', 'user04@example.com')
     ) AS v(ext, biz, area_code, email)
         JOIN businesses b ON b.code = v.biz
         JOIN courses c ON c.business_id = b.id AND c.external_key = v.ext;

-- =========================================================
-- 12. 할 일 템플릿 (운영팀 task_templates.csv)
--     base: 시작일 START / 종료일 END / 월주기종료일 CYCLE_END / 상시 ALWAYS
-- =========================================================
INSERT INTO task_templates (business_id, template_key, name, stage, area_id, tags, base_type,
                            offset_days, offset_days_long, offset_days_short, performer, system_name, document_id, needs_review)
SELECT b.id, v.k, v.name, v.stage, (SELECT id FROM areas WHERE code = v.area_code), v.tags::text[], v.base,
       v.off, v.off_long, v.off_short, v.performer, v.sys,
       (SELECT d.id FROM documents d WHERE d.business_id = b.id AND d.title = v.doc_title), v.review
FROM (VALUES
          ('BIZ1', 'T1-01', '참여자 모집 공고 게시', '준비', 'area1', '{모집}', 'START', -42, -56, -35, '담당자', '시스템 A', '운영 업무 안내서 (예시)', false),
          ('BIZ1', 'T1-02', '선발 결과 정리', '준비', 'area1', '{모집}', 'START', -7, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, true),
          ('BIZ1', 'T1-03', '시설과 장비 점검', '준비', 'area1', '{시설}', 'START', -5, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ1', 'T1-04', '개강 안내 발송', '준비', 'area1', '{안내}', 'START', -3, NULL::int, NULL::int, '담당자', '시스템 A', '운영 업무 안내서 (예시)', false),
          ('BIZ1', 'T1-05', '참여자 명단 등록', '준비', 'area2', '{행정}', 'START', 2, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-06', '월간 출석 확인', '진행', 'area2', '{출석,월간}', 'CYCLE_END', 3, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-07', '월간 비용 정산 자료 제출', '진행', 'area2', '{정산,월간}', 'CYCLE_END', 7, NULL::int, NULL::int, '담당자', '시스템 C', '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-08', '월간 진행 점검 메모', '진행', 'area1', '{점검,월간}', 'CYCLE_END', 0, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ1', 'T1-09', '이탈 위험 참여자 점검', '진행', 'area1', '{점검}', 'START', 14, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, true),
          ('BIZ1', 'T1-10', '중간 만족도 조사', '진행', 'area1', '{설문}', 'START', 45, 60, 30, '담당자', '시스템 A', NULL::text, false),
          ('BIZ1', 'T1-11', '종료 안내 발송', '종료', 'area1', '{안내}', 'END', -10, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, false),
          ('BIZ1', 'T1-12', '종료 만족도 조사', '종료', 'area1', '{설문}', 'END', -3, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, false),
          ('BIZ1', 'T1-13', '수료 결과 보고', '종료', 'area2', '{행정,보고}', 'END', 5, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-14', '증빙 자료 보관', '종료', 'area2', '{행정}', 'END', 14, NULL::int, NULL::int, '담당자', NULL::text, '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-15', '사후 연락 1차', '사후', 'area3', '{사후관리}', 'END', 30, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ1', 'T1-16', '사후 결과 집계', '사후', 'area3', '{사후관리,보고}', 'END', 90, 90, 60, '담당자', '시스템 C', '운영 업무 안내서 (예시)', true),
          ('BIZ1', 'T1-17', '주간 공지 확인', '상시', 'area1', '{상시}', 'ALWAYS', 0, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ1', 'T1-18', '문의함 확인', '상시', 'area3', '{상시}', 'ALWAYS', 0, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ2', 'T2-01', '신청 접수 시작 안내', '준비', 'area1', '{모집}', 'START', -21, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, false),
          ('BIZ2', 'T2-02', '참여자 확정', '준비', 'area1', '{모집}', 'START', -2, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, true),
          ('BIZ2', 'T2-03', '참여자 명단 등록', '준비', 'area2', '{행정}', 'START', 1, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ2', 'T2-04', '월간 출석 확인', '진행', 'area2', '{출석,월간}', 'CYCLE_END', 2, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ2', 'T2-05', '월간 비용 정산 자료 제출', '진행', 'area2', '{정산,월간}', 'CYCLE_END', 5, NULL::int, NULL::int, '담당자', '시스템 C', '운영 업무 안내서 (예시)', true),
          ('BIZ2', 'T2-06', '중간 점검 회의록', '진행', 'area1', '{점검}', 'START', 21, NULL::int, NULL::int, '리더', NULL::text, NULL::text, false),
          ('BIZ2', 'T2-07', '종료 만족도 조사', '종료', 'area1', '{설문}', 'END', -2, NULL::int, NULL::int, '담당자', '시스템 A', NULL::text, false),
          ('BIZ2', 'T2-08', '수료 결과 보고', '종료', 'area2', '{행정,보고}', 'END', 3, NULL::int, NULL::int, '담당자', '시스템 B', '운영 업무 안내서 (예시)', true),
          ('BIZ2', 'T2-09', '사후 연락', '사후', 'area3', '{사후관리}', 'END', 14, NULL::int, NULL::int, '담당자', NULL::text, NULL::text, false),
          ('BIZ2', 'T2-10', '사후 결과 집계', '사후', 'area3', '{사후관리,보고}', 'END', 45, NULL::int, NULL::int, '담당자', '시스템 C', '운영 업무 안내서 (예시)', true)
     ) AS v(biz, k, name, stage, area_code, tags, base, off, off_long, off_short, performer, sys, doc_title, review)
         JOIN businesses b ON b.code = v.biz;

-- =========================================================
-- 13. 할 일 (템플릿을 과정에 적용한 결과를 SQL로 계산, API 명세 16절 규칙)
--     마감: 기준일 + 오프셋(LONG/SHORT 개별 값이 없으면 기본 오프셋). 토·일·공휴일·회사휴무일이면 전 영업일로 계속 당긴다.
--     월 주기: 시작일 한 달 뒤 같은 날짜의 전날이 종료, 그 날짜가 없으면 다음 달 말일.
--             다음 주기는 직전 종료일 + 1, 마지막은 과정 종료일로 절단. 주기 자체는 당기지 않는다.
--     상시(ALWAYS)는 과정마다 하나, 날짜 없음.
--     마감을 이 SQL이 따로 계산한다. 앱의 마감 계산(DueDateCalculator) 규칙이 바뀌면 이 부분도 같이 고친다.
--     완료·확인 상태, 처리 이력, 알림은 시드를 넣는 날(CURRENT_DATE)에 따라 건수가 달라진다.
-- =========================================================
WITH RECURSIVE cyc(course_id, n, cs, ce, end_date) AS (
    SELECT c.id, 1, c.start_date, LEAST(CASE WHEN extract(day FROM (c.start_date + interval '1 month')) <> extract(day FROM c.start_date) THEN (c.start_date + interval '1 month')::date ELSE (c.start_date + interval '1 month')::date - 1 END, c.end_date), c.end_date FROM courses c
    UNION ALL
    SELECT course_id, n + 1, ce + 1, LEAST(CASE WHEN extract(day FROM ((ce + 1) + interval '1 month')) <> extract(day FROM (ce + 1)) THEN ((ce + 1) + interval '1 month')::date ELSE ((ce + 1) + interval '1 month')::date - 1 END, end_date), end_date FROM cyc WHERE ce < end_date
)
INSERT INTO tasks (business_id, course_id, template_id, area_id, title, needs_review, document_id,
                   cycle_no, cycle_start, cycle_end, base_date, offset_days, raw_date, due_date, shift_reasons, base_type)
SELECT c.business_id, c.id, t.id, t.area_id, t.name, t.needs_review, t.document_id,
       COALESCE(cy.n, 0), cy.cs, cy.ce, b.base_date, o.off, r.raw_date, s.due_date, COALESCE(sr.reasons, '{}'::text[]), t.base_type
FROM courses c
         JOIN task_templates t ON t.business_id = c.business_id AND t.active
         LEFT JOIN cyc cy ON cy.course_id = c.id AND t.base_type = 'CYCLE_END'
         CROSS JOIN LATERAL (SELECT CASE t.base_type WHEN 'START' THEN c.start_date WHEN 'END' THEN c.end_date
                                                     WHEN 'CYCLE_END' THEN cy.ce END AS base_date) b
         CROSS JOIN LATERAL (SELECT CASE WHEN t.base_type = 'ALWAYS' THEN 0
                                         WHEN c.length_type = 'LONG' THEN COALESCE(t.offset_days_long, t.offset_days)
                                         ELSE COALESCE(t.offset_days_short, t.offset_days) END AS off) o
         CROSS JOIN LATERAL (SELECT b.base_date + o.off AS raw_date) r
         CROSS JOIN LATERAL (
    SELECT max(d::date) AS due_date
    FROM generate_series(r.raw_date - 14, r.raw_date, interval '1 day') d
    WHERE extract(dow FROM d) NOT IN (0, 6)
      AND NOT EXISTS (SELECT 1 FROM holidays h WHERE h.holiday_date = d::date)) s
         CROSS JOIN LATERAL (
    SELECT array_agg(DISTINCT x.reason) AS reasons
    FROM (SELECT CASE
                     WHEN extract(dow FROM d) = 6 THEN 'SATURDAY'
                     WHEN extract(dow FROM d) = 0 THEN 'SUNDAY'
                     WHEN EXISTS (SELECT 1 FROM holidays h WHERE h.holiday_date = d::date AND h.source = 'API')
                         THEN 'PUBLIC_HOLIDAY'
                     ELSE 'COMPANY_HOLIDAY' END AS reason
          FROM generate_series(s.due_date + 1, r.raw_date, interval '1 day') d) x) sr
WHERE t.base_type <> 'CYCLE_END' OR cy.n IS NOT NULL;

-- 할 일 담당자 = 그 과정에서 그 영역을 맡은 사람 (미배정 영역은 담당자 없음)
INSERT INTO task_assignees (task_id, user_id)
SELECT t.id, ca.user_id
FROM tasks t
         JOIN course_assignees ca ON ca.course_id = t.course_id AND ca.area_id = t.area_id;

-- 완료·확인 상태 (시드를 넣는 날 기준)
--   마감이 3일 넘게 지난 일은 완료로 두되 6건에 1건은 남겨 마감 지남을 만든다.
--   종료된 조직(공개 조회) 과정은 전부 완료.
--   확인이 필요한 일은 4건에 1건을 확인 대기로 남기고, 확인자는 그 조직 리더(없으면 admin01).
UPDATE tasks t
SET status = 'DONE',
    completed_by = COALESCE(
            (SELECT min(ca.user_id) FROM course_assignees ca WHERE ca.course_id = t.course_id AND ca.area_id = t.area_id),
            (SELECT id FROM users WHERE email = 'admin01@example.com')),
    completed_at = (t.due_date - 1 + time '10:00')::timestamptz,
    reviewed_by = CASE WHEN t.needs_review AND (o.is_public OR t.id % 4 <> 0) THEN COALESCE(
        (SELECT ur.user_id FROM user_roles ur
          WHERE ur.role = 'LEADER' AND ur.scope_type = 'ORG_UNIT' AND ur.scope_org_unit_id = c.org_unit_id
          ORDER BY ur.user_id LIMIT 1),
        (SELECT id FROM users WHERE email = 'admin01@example.com')) END,
    reviewed_at = CASE WHEN t.needs_review AND (o.is_public OR t.id % 4 <> 0)
                       THEN (t.due_date + time '10:00')::timestamptz END
FROM courses c
JOIN org_units o ON o.id = c.org_unit_id
WHERE c.id = t.course_id
  AND t.due_date IS NOT NULL
  AND t.due_date < CURRENT_DATE - 3
  AND (o.is_public OR t.id % 6 <> 0);

-- 처리 이력. 담당자가 없는 할 일은 관리자가 대신 처리한 것으로 기록한다.
INSERT INTO completion_logs (task_id, course_id, action, acted_as, actor_id, raw_date, due_date, created_at)
SELECT t.id, t.course_id, 'COMPLETE',
       CASE WHEN EXISTS (SELECT 1 FROM task_assignees ta WHERE ta.task_id = t.id AND ta.user_id = t.completed_by)
                THEN 'SELF' ELSE 'ON_BEHALF' END,
       t.completed_by, t.raw_date, t.due_date, t.completed_at
FROM tasks t WHERE t.status = 'DONE';

INSERT INTO completion_logs (task_id, course_id, action, acted_as, actor_id, raw_date, due_date, created_at)
SELECT id, course_id, 'REVIEW', 'SELF', reviewed_by, raw_date, due_date, reviewed_at
FROM tasks WHERE reviewed_at IS NOT NULL;

-- 포털 알림 (읽지 않음). 마감 지남 / 임박(영업일 3일 이내)만 만든다. 7일 안 마감은 화면 표시라 기록하지 않는다.
INSERT INTO alerts (task_id, stage, recipient_id, alert_date, channel, sent_at, result)
SELECT t.id, CASE WHEN t.due_date < CURRENT_DATE THEN 'OVERDUE' ELSE 'DUE_SOON' END,
       ta.user_id, CURRENT_DATE, 'PORTAL', now(), 'SENT'
FROM tasks t
         JOIN task_assignees ta ON ta.task_id = t.id
WHERE t.status = 'TODO' AND t.due_date IS NOT NULL
  AND t.due_date >= CURRENT_DATE - 14
  AND t.due_date <= (SELECT d::date FROM generate_series(CURRENT_DATE + 1, CURRENT_DATE + 14, interval '1 day') d
                     WHERE extract(dow FROM d) NOT IN (0, 6)
                       AND NOT EXISTS (SELECT 1 FROM holidays h WHERE h.holiday_date = d::date)
                     ORDER BY d LIMIT 1 OFFSET 2);

-- =========================================================
-- 14. 설정 (운영팀 settings.json 중 DB 키로 옮긴 것). 웹훅 URL·테스트 비밀번호는 환경변수라 넣지 않는다.
--     auth_mode, timezone, base_path 는 환경 설정이고 ask_candidates(3)는 설정 행이 없다.
-- =========================================================
INSERT INTO settings (setting_key, setting_value, updated_by)
SELECT v.k, v.val, (SELECT id FROM users WHERE email = 'admin01@example.com')
FROM (VALUES
          ('allowed_domains',      'example.com'),
          ('due_soon_days',        '3'),
          ('digest_send_time',     '09:00'),
          ('alert_channel',        'discord'),
          ('confidence_threshold', '0.6')
     ) AS v(k, val);

-- =========================================================
-- 15. 물어보기 지식 (운영팀 qa.csv, intents.csv, intent_examples.csv)
--     business 가 비어 있거나 두 사업이면 두 사업 모두에 넣는다.
-- =========================================================
INSERT INTO qa_items (business_id, qa_key, question, answer, document_id, page_no)
SELECT b.id, v.k, v.q, v.a, (SELECT d.id FROM documents d WHERE d.business_id = b.id AND d.title = v.doc_title), v.page
FROM businesses b
         CROSS JOIN (VALUES
                         ('QA-01', '연차는 어떻게 신청하나요?', '사용일 3영업일 전까지 근태 시스템(시스템 D)에서 신청하고 리더가 승인합니다. 반차는 4시간 단위입니다.', '사내 생활 안내서 (예시)', 1),
                         ('QA-02', '아파서 출근이 어려우면 어떻게 하나요?', '당일 오전 10시 전까지 리더에게 메신저로 알리고, 출근 후 근태 시스템에 병가로 등록합니다. 3일 이상이면 진단서를 냅니다.', '사내 생활 안내서 (예시)', 1),
                         ('QA-03', '비품은 어떻게 신청하나요?', '매주 수요일 18시까지 비품 신청서를 내면 다음 주 월요일에 받습니다. 5만원 이상 물품은 리더 승인이 필요합니다.', '사내 생활 안내서 (예시)', 2),
                         ('QA-04', '택배는 어디서 찾나요?', '1층 택배 보관함에 놓입니다. 개인 택배는 3일 보관하며, 회사 우편물은 안내 데스크가 받습니다.', '사내 생활 안내서 (예시)', 2),
                         ('QA-05', '회의실은 어떻게 예약하나요?', '사내 캘린더에서 예약하며 한 번에 최대 2시간입니다. 시작 10분이 지나도 체크인이 없으면 자동 취소됩니다.', '사내 생활 안내서 (예시)', 3),
                         ('QA-06', '재택근무 규칙은?', '주 2회까지, 전날 18시까지 등록합니다. 10시부터 16시까지는 메신저 접속을 유지합니다(코어타임).', '사내 생활 안내서 (예시)', 4),
                         ('QA-07', '경조사 지원은 어떻게 받나요?', '본인 결혼 휴가 5일, 직계가족 장례 휴가 3일이며 경조금은 기준표를 따릅니다. 경조일로부터 30일 안에 신청합니다.', '사내 생활 안내서 (예시)', 5),
                         ('QA-08', '교육비 지원 한도는?', '1인 연 100만원까지이며, 수강 전에 신청하고 수료증과 영수증을 내면 지급합니다.', '사내 생활 안내서 (예시)', 6),
                         ('QA-09', '출장은 언제까지 신청하나요?', '출발 3영업일 전까지 출장 신청서를 올립니다. 일비는 하루 2만원, 숙박은 1박 10만원까지입니다.', '출장 및 경비 처리 기준 (예시)', 1),
                         ('QA-10', '법인카드를 쓴 뒤 할 일은?', '사용일로부터 7일 안에 경비 시스템에 사용 내역과 영수증을 등록합니다. 식대는 1인 1만2천원이 상한입니다.', '출장 및 경비 처리 기준 (예시)', 2),
                         ('QA-10b', '개인 카드로 낸 비용은 어떻게 돌려받나요?', '영수증을 30일 안에 경비 시스템에 올리면 다음 달 급여일에 함께 지급합니다. 영수증을 잃어버렸으면 카드 사용 내역과 사유서를 냅니다.', '출장 및 경비 처리 기준 (예시)', 3),
                         ('QA-11', '비밀번호 규칙은?', '12자 이상, 90일마다 바꿉니다. 5번 틀리면 계정이 잠기며 보안 담당에게 잠금 해제를 요청합니다.', '정보 보안 수칙 (예시)', 1),
                         ('QA-12', '와이파이 이름과 비밀번호는?', '직원용은 OFFICE-STAFF(회사 계정으로 로그인), 손님용은 OFFICE-GUEST이며 손님용 비밀번호는 매일 바뀌어 안내 데스크에서 알려줍니다.', '정보 보안 수칙 (예시)', 2),
                         ('QA-13', '주차는 어떻게 하나요?', '방문객은 안내 데스크 등록 시 2시간 무료입니다. 직원 정기 주차는 매월 20일까지 다음 달분을 신청합니다.', '사내 생활 안내서 (예시)', 6)
) AS v(k, q, a, doc_title, page);

INSERT INTO intents (business_id, intent_key, name, target_type, target_qa_id, target_document_id, target_screen_path)
SELECT b.id, v.k, v.name, v.ttype, qa.id, d.id, v.path
FROM businesses b
         CROSS JOIN (VALUES
                         ('annual_leave', '연차 신청', 'QA', 'QA-01', NULL::text, NULL::text),
                         ('sick_leave', '병가와 갑작스러운 결근', 'QA', 'QA-02', NULL::text, NULL::text),
                         ('supplies', '비품 신청', 'QA', 'QA-03', NULL::text, NULL::text),
                         ('parcel', '택배와 우편', 'QA', 'QA-04', NULL::text, NULL::text),
                         ('meeting_room', '회의실 예약', 'QA', 'QA-05', NULL::text, NULL::text),
                         ('remote_work', '재택근무', 'QA', 'QA-06', NULL::text, NULL::text),
                         ('family_event', '경조사', 'QA', 'QA-07', NULL::text, NULL::text),
                         ('education_support', '교육비 지원', 'QA', 'QA-08', NULL::text, NULL::text),
                         ('business_trip', '출장 신청', 'QA', 'QA-09', NULL::text, NULL::text),
                         ('expense', '경비 정산과 법인카드', 'QA', 'QA-10', NULL::text, NULL::text),
                         ('password', '비밀번호와 계정', 'QA', 'QA-11', NULL::text, NULL::text),
                         ('wifi', '와이파이', 'QA', 'QA-12', NULL::text, NULL::text),
                         ('parking', '주차', 'QA', 'QA-13', NULL::text, NULL::text),
                         ('privacy', '개인정보 다루기', 'DOC', NULL::text, '정보 보안 수칙 (예시)', NULL::text),
                         ('my_tasks', '내 할 일 보기', 'SCREEN', NULL::text, NULL::text, '/my-tasks'),
                         ('due_rule', '마감일 당김 규칙', 'DOC', NULL::text, '운영 업무 안내서 (예시)', NULL::text)
) AS v(k, name, ttype, qa_key, doc_title, path)
         LEFT JOIN qa_items qa ON qa.business_id = b.id AND qa.qa_key = v.qa_key
         LEFT JOIN documents d ON d.business_id = b.id AND d.title = v.doc_title;

INSERT INTO intent_examples (intent_id, question)
SELECT i.id, v.example
FROM (VALUES
          ('annual_leave', '연차 어떻게 신청해요'),
          ('annual_leave', '휴가 쓰려면 어디서 신청하나요'),
          ('annual_leave', '연차 며칠 전에 올려야 돼요'),
          ('annual_leave', '반차도 쓸 수 있나요'),
          ('annual_leave', '다음 주 금요일 쉬고 싶은데 절차가 뭐예요'),
          ('annual_leave', '휴가 승인은 누가 해요'),
          ('annual_leave', '연차 신청 마감이 있나요'),
          ('annual_leave', '오후 반차 신청 방법'),
          ('sick_leave', '아파서 오늘 못 나갈 것 같아요'),
          ('sick_leave', '병가는 어떻게 처리해요'),
          ('sick_leave', '갑자기 몸이 안 좋을 때 연락은 누구한테'),
          ('sick_leave', '병가 쓰면 진단서 필요해요'),
          ('sick_leave', '당일에 결근하게 되면 어떻게 해요'),
          ('sick_leave', '독감 걸렸는데 며칠 쉬어도 되나요'),
          ('sick_leave', '병원 가야 해서 늦을 것 같아요'),
          ('sick_leave', '병가 신청 기한'),
          ('supplies', '모니터 하나 더 받을 수 있나요'),
          ('supplies', '비품 신청은 어디서 해요'),
          ('supplies', '볼펜이랑 노트 필요해요'),
          ('supplies', '키보드가 고장났어요 새로 받으려면'),
          ('supplies', '사무용품 신청 마감일'),
          ('supplies', '비품 언제 나와요'),
          ('supplies', '비싼 장비도 신청 가능한가요'),
          ('supplies', '마우스 교체 요청'),
          ('parcel', '택배 어디로 와요'),
          ('parcel', '회사로 개인 택배 받아도 되나요'),
          ('parcel', '택배 보관함 위치'),
          ('parcel', '우편물은 누가 받아줘요'),
          ('parcel', '택배가 왔다는데 못 찾겠어요'),
          ('parcel', '택배 며칠 보관해줘요'),
          ('parcel', '반품 택배 보내려면'),
          ('parcel', '등기 우편 받는 곳'),
          ('meeting_room', '회의실 예약하려면'),
          ('meeting_room', '회의실 몇 시간까지 잡을 수 있어요'),
          ('meeting_room', '회의실 예약 취소는'),
          ('meeting_room', '큰 회의실 있나요'),
          ('meeting_room', '예약해 놓고 안 쓰면 어떻게 돼요'),
          ('meeting_room', '회의실 화상장비 사용법'),
          ('meeting_room', '회의실 비어 있는지 확인하는 법'),
          ('meeting_room', '오늘 오후 회의실 잡고 싶어요'),
          ('remote_work', '재택 신청 어떻게 해요'),
          ('remote_work', '재택근무 일주일에 몇 번 돼요'),
          ('remote_work', '재택할 때 근무 시간 규칙'),
          ('remote_work', '재택 전날까지 신청해야 해요'),
          ('remote_work', '집에서 일해도 되는 날'),
          ('remote_work', '재택 중 회의 참석은'),
          ('remote_work', '재택 신청 마감 시간'),
          ('remote_work', '코어타임이 뭐예요'),
          ('family_event', '결혼하면 휴가 며칠이에요'),
          ('family_event', '경조사 지원 신청'),
          ('family_event', '조의금 지원 받을 수 있나요'),
          ('family_event', '부모님 칠순도 경조사인가요'),
          ('family_event', '경조 휴가 신청 방법'),
          ('family_event', '경조금 얼마 나와요'),
          ('family_event', '경조사 신청 기한'),
          ('family_event', '출산 축하금 있나요'),
          ('education_support', '외부 강의 들으면 지원돼요'),
          ('education_support', '교육비 지원 한도'),
          ('education_support', '자격증 시험비도 지원해요'),
          ('education_support', '온라인 강의 수강료 환급'),
          ('education_support', '교육비 신청은 언제 해요'),
          ('education_support', '책 사는 것도 지원되나요'),
          ('education_support', '교육 지원 받고 나서 제출할 것'),
          ('education_support', '세미나 참가비 지원'),
          ('business_trip', '출장 가려면 뭐부터 해요'),
          ('business_trip', '출장 신청 며칠 전에 해야 돼요'),
          ('business_trip', '지방 출장 숙박 지원'),
          ('business_trip', '출장 일비 있어요'),
          ('business_trip', '해외 출장 절차'),
          ('business_trip', '출장 승인 받는 법'),
          ('business_trip', '당일치기 출장도 신청해요'),
          ('business_trip', '출장 숙소 금액 상한'),
          ('expense', '영수증 정산은 어떻게 해요'),
          ('expense', '법인카드 쓰고 나서 할 일'),
          ('expense', '출장비 정산 기한'),
          ('expense', '식대 한도가 얼마예요'),
          ('expense', '개인 카드로 결제했는데 돌려받으려면'),
          ('expense', '법인카드 사용 내역 등록'),
          ('expense', '영수증 잃어버렸어요'),
          ('expense', '택시비 정산'),
          ('password', '비밀번호 바꿔야 한대요'),
          ('password', '비밀번호 몇 자리 이상'),
          ('password', '계정이 잠겼어요'),
          ('password', '비밀번호 잊어버렸어요'),
          ('password', '비밀번호 변경 주기'),
          ('password', '2단계 인증 설정'),
          ('password', '로그인이 안 돼요'),
          ('password', '계정 잠금 풀어주세요'),
          ('wifi', '와이파이 비번 뭐예요'),
          ('wifi', '손님용 와이파이'),
          ('wifi', '인터넷이 안 돼요'),
          ('wifi', '회사 와이파이 이름'),
          ('wifi', '노트북 무선 연결'),
          ('wifi', '게스트 와이파이 비밀번호 어디서 알아요'),
          ('wifi', '와이파이가 자꾸 끊겨요'),
          ('wifi', '개인 휴대폰 와이파이 연결'),
          ('parking', '주차 되나요'),
          ('parking', '방문객 주차 몇 시간 무료'),
          ('parking', '직원 정기 주차 신청'),
          ('parking', '주차 등록은 어디서'),
          ('parking', '차 가져가도 돼요'),
          ('parking', '주차비 지원'),
          ('parking', '외부 손님 주차 등록'),
          ('parking', '월 주차 신청 마감'),
          ('privacy', '참여자 명단 파일 밖으로 보내도 돼요'),
          ('privacy', '개인정보 들어간 파일 어떻게 보관'),
          ('privacy', '주민번호를 메신저로 보내도 되나요'),
          ('privacy', '개인정보 파일 암호'),
          ('privacy', '명단 출력해도 되나요'),
          ('privacy', '개인정보 실수로 보냈어요'),
          ('privacy', '외부에 자료 공유할 때 주의'),
          ('privacy', '개인정보 보관 기간'),
          ('my_tasks', '내 할 일 어디서 봐요'),
          ('my_tasks', '오늘 해야 할 일 목록'),
          ('my_tasks', '마감 지난 일 보여줘'),
          ('my_tasks', '이번 주 할 일'),
          ('my_tasks', '내가 맡은 과정 할 일'),
          ('my_tasks', '기한 지난 거 있나'),
          ('my_tasks', '다음 마감 뭐예요'),
          ('my_tasks', '할 일 목록 열어줘'),
          ('due_rule', '마감일이 왜 하루 당겨졌어요'),
          ('due_rule', '마감이 주말이면 어떻게 돼요'),
          ('due_rule', '공휴일에 마감이면'),
          ('due_rule', '마감일 계산 기준'),
          ('due_rule', '원래 날짜랑 마감이 달라요'),
          ('due_rule', '영업일 기준이 뭐예요'),
          ('due_rule', '월 단위 주기는 어떻게 세요'),
          ('due_rule', '과정 종료일 바뀌면 마감도 바뀌어요')
     ) AS v(k, example)
         JOIN intents i ON i.intent_key = v.k;

-- 질문 기록 (사업 1). eval_questions.csv 의 질문 일부를 썼고 개인정보 경고 질문은 기록을 만들지 않는다.
INSERT INTO question_logs (business_id, user_id, question, result_type, intent_id, no_answer,
                           selected_intent_id, status, resolution, linked_intent_id,
                           model_version, content_version, created_at)
SELECT (SELECT id FROM businesses WHERE code = 'BIZ1'),
       (SELECT id FROM users WHERE email = v.email),
       v.q, v.rtype,
       (SELECT i.id FROM intents i WHERE i.business_id = (SELECT id FROM businesses WHERE code = 'BIZ1') AND i.intent_key = v.intent_key),
       v.no_answer, NULL, v.status, v.resolution,
       (SELECT i.id FROM intents i WHERE i.business_id = (SELECT id FROM businesses WHERE code = 'BIZ1') AND i.intent_key = v.linked_key),
       'seed', 'seed', now() - v.ago
FROM (VALUES
          ('user01@example.com', '연차 사용 신청은 어느 시스템에서 해요', 'QA_ANSWER',        'annual_leave', false, 'OPEN',     NULL::text, NULL::text, interval '3 days'),
          ('user03@example.com', '제 담당 할 일 보여주세요',               'SCREEN_LINK',      'my_tasks',     false, 'OPEN',     NULL, NULL, interval '2 days'),
          ('user05@example.com', '자료 외부 반출 규칙',                    'DOCUMENT_EXCERPT', 'privacy',      false, 'OPEN',     NULL, NULL, interval '2 days'),
          ('user02@example.com', '일정 바뀌면 끝낸 일도 다시 계산돼요',    'CANDIDATES',       NULL,           false, 'OPEN',     NULL, NULL, interval '1 day'),
          ('user07@example.com', '구내식당 메뉴 알려줘',                   'NO_EVIDENCE',      NULL,           true,  'OPEN',     NULL, NULL, interval '1 day'),
          ('user09@example.com', '사내 동호회 가입하고 싶어요',            'NO_EVIDENCE',      NULL,           true,  'OPEN',     NULL, NULL, interval '5 hours'),
          ('user04@example.com', '방문객 인터넷 쓰게 해주고 싶어요',       'NO_EVIDENCE',      NULL,           true,  'RESOLVED', '와이파이 의도로 연결함', 'wifi', interval '4 days')
     ) AS v(email, q, rtype, intent_key, no_answer, status, resolution, linked_key, ago);

INSERT INTO question_log_candidates (question_log_id, rank_no, intent_id, score)
SELECT l.id, v.rank_no, i.id, v.score
FROM (VALUES
          ('일정 바뀌면 끝낸 일도 다시 계산돼요', 1, 'due_rule', 0.5812),
          ('일정 바뀌면 끝낸 일도 다시 계산돼요', 2, 'my_tasks', 0.4731),
          ('일정 바뀌면 끝낸 일도 다시 계산돼요', 3, 'privacy',  0.4105)
     ) AS v(q, rank_no, intent_key, score)
         JOIN question_logs l ON l.question = v.q
         JOIN intents i ON i.intent_key = v.intent_key AND i.business_id = l.business_id;

COMMIT;

-- 확인용
--   SELECT status, count(*) FROM users GROUP BY status;
--   SELECT c.external_key, t.status, count(*) FROM tasks t JOIN courses c ON c.id = t.course_id GROUP BY 1, 2 ORDER BY 1, 2;

-- =========================================================
-- 열람 담당자의 배정. user01의 과정·할 일 배정을 그대로 복사한다.
-- =========================================================
INSERT INTO course_assignees (course_id, area_id, user_id)
SELECT course_id, area_id, (SELECT id FROM users WHERE email = 'viewuser01@example.com')
FROM course_assignees
WHERE user_id = (SELECT id FROM users WHERE email = 'user01@example.com');

INSERT INTO task_assignees (task_id, user_id)
SELECT task_id, (SELECT id FROM users WHERE email = 'viewuser01@example.com')
FROM task_assignees
WHERE user_id = (SELECT id FROM users WHERE email = 'user01@example.com');
