-- dev-seed.sql이 넣은 예시 데이터만 지운다 (인수 조건: 한 명령으로 예시 데이터만 삭제, #53)
--
-- 고르는 기준
--   - 사업·조직 단위·영역·문서 종류: 시드와 코드와 이름이 둘 다 같은 행만.
--     운영 측이 이름을 실제 값으로 바꿨다면 실제 데이터로 보고 남긴다
--   - 사용자: 시드가 넣은 example.com 이메일 목록에 있는 사람만
--   - 과정: 사업과 외부 키와 과정명이 모두 시드와 같은 것만. 그 과정에 딸린 할 일·담당자·처리 이력·알림은
--     시연 중에 생긴 것까지 함께 지운다
--   - 템플릿·Q&A·의도: 사업과 키와 이름이 모두 시드와 같은 것만. 의도의 예시 질문은 함께 지운다
--   - 문서: 시드 사업의 시드 제목이면서 저장 경로가 seed/ 아래이거나 시드 링크인 것만.
--     예시 문서만으로 구성한 판 묶음도 지운다. 문서 색인 버전과 조각은 문서와 함께 지워진다(ON DELETE CASCADE)
--   - 질문 기록: model_version과 content_version이 둘 다 seed인 기록과 그 후보만
--   - 공휴일·설정: 날짜·이름·출처, 키·값이 시드와 모두 같은 행만. 운영에서도 쓰는 표라 다른 행은 건드리지 않는다.
--     같은 공휴일을 API가 받아 둔 행도 값이 같으면 함께 지워지며, 다음 갱신 때 다시 들어온다
--   - 그 사용자에게만 딸린 가입 신청·역할·담당 영역·멱등 키는 함께 지운다
--
-- 지우지 않는 것
--   시연 중에 만든 과정·문서·감사 로그 등이 위 행을 가리키면 외래키가 삭제를 막는다
--   (예: 시드가 아닌 과정의 할 일이 시드 템플릿을 쓰는 경우, 감사 로그가 시드 사용자를 가리키는 경우).
--   전체가 한 트랜잭션이라 그때는 아무것도 지워지지 않는다(일부만 지워진 상태가 남지 않는다).
--   그런 데이터까지 지우는 규칙은 아직 정하지 않았다(#53)
--
-- 업로드 폴더의 seed/BIZ1, seed/BIZ2 PDF는 이 SQL이 지우지 못한다. docs/DEPLOY.md 6절을 따른다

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
SELECT id, code FROM businesses
WHERE (code, name) IN (VALUES ('BIZ1', '사업 1'), ('BIZ2', '사업 2'));

CREATE TEMP TABLE seed_courses ON COMMIT DROP AS
SELECT c.id FROM courses c
                     JOIN seed_businesses b ON b.id = c.business_id
WHERE (b.code, c.external_key, c.name) IN (VALUES
                                               ('BIZ1', 'C-0001~3', '예시 과정 A 3회차'),
                                               ('BIZ1', 'C-0002~5', '예시 과정 B 5회차'),
                                               ('BIZ1', 'C-0003~2', '예시 과정 C 2회차'),
                                               ('BIZ2', 'C-0004~1', '예시 과정 D 1회차'),
                                               ('BIZ2', 'C-0005~2', '예시 과정 E 2회차'),
                                               ('BIZ1', 'C-0006~4', '예시 과정 F 4회차'),
                                               ('BIZ1', 'C-0007~1', '예시 과정 G 1회차'),
                                               ('BIZ1', 'C-0001~4', '예시 과정 A 4회차'),
                                               ('BIZ2', 'C-0008~1', '예시 과정 H 1회차'),
                                               ('BIZ2', 'C-0009~3', '예시 과정 I 3회차'),
                                               ('BIZ1', 'C-0010~1', '예시 과정 J 1회차'),
                                               ('BIZ1', 'C-0011~2', '예시 과정 K 2회차'),
                                               ('BIZ2', 'C-0012~1', '예시 과정 L 1회차'),
                                               ('BIZ1', 'C-0013~6', '예시 과정 M 6회차'),
                                               ('BIZ2', 'C-0014~1', '예시 과정 N 1회차'),
                                               ('BIZ1', 'C-0015~2', '예시 과정 O 2회차'),
                                               ('BIZ2', 'C-0016~1', '예시 과정 P 1회차'),
                                               ('BIZ1', 'C-0017~1', '예시 과정 Q 1회차'),
                                               ('BIZ2', 'C-0018~2', '예시 과정 R 2회차'),
                                               ('BIZ2', 'C-0019~1', '예시 과정 S 1회차'));

CREATE TEMP TABLE seed_tasks ON COMMIT DROP AS
SELECT id FROM tasks WHERE course_id IN (SELECT id FROM seed_courses);

CREATE TEMP TABLE seed_templates ON COMMIT DROP AS
SELECT t.id FROM task_templates t
                     JOIN seed_businesses b ON b.id = t.business_id
WHERE (b.code, t.template_key, t.name) IN (VALUES
                                               ('BIZ1', 'T1-01', '참여자 모집 공고 게시'),
                                               ('BIZ1', 'T1-02', '선발 결과 정리'),
                                               ('BIZ1', 'T1-03', '시설과 장비 점검'),
                                               ('BIZ1', 'T1-04', '개강 안내 발송'),
                                               ('BIZ1', 'T1-05', '참여자 명단 등록'),
                                               ('BIZ1', 'T1-06', '월간 출석 확인'),
                                               ('BIZ1', 'T1-07', '월간 비용 정산 자료 제출'),
                                               ('BIZ1', 'T1-08', '월간 진행 점검 메모'),
                                               ('BIZ1', 'T1-09', '이탈 위험 참여자 점검'),
                                               ('BIZ1', 'T1-10', '중간 만족도 조사'),
                                               ('BIZ1', 'T1-11', '종료 안내 발송'),
                                               ('BIZ1', 'T1-12', '종료 만족도 조사'),
                                               ('BIZ1', 'T1-13', '수료 결과 보고'),
                                               ('BIZ1', 'T1-14', '증빙 자료 보관'),
                                               ('BIZ1', 'T1-15', '사후 연락 1차'),
                                               ('BIZ1', 'T1-16', '사후 결과 집계'),
                                               ('BIZ1', 'T1-17', '주간 공지 확인'),
                                               ('BIZ1', 'T1-18', '문의함 확인'),
                                               ('BIZ2', 'T2-01', '신청 접수 시작 안내'),
                                               ('BIZ2', 'T2-02', '참여자 확정'),
                                               ('BIZ2', 'T2-03', '참여자 명단 등록'),
                                               ('BIZ2', 'T2-04', '월간 출석 확인'),
                                               ('BIZ2', 'T2-05', '월간 비용 정산 자료 제출'),
                                               ('BIZ2', 'T2-06', '중간 점검 회의록'),
                                               ('BIZ2', 'T2-07', '종료 만족도 조사'),
                                               ('BIZ2', 'T2-08', '수료 결과 보고'),
                                               ('BIZ2', 'T2-09', '사후 연락'),
                                               ('BIZ2', 'T2-10', '사후 결과 집계'));

CREATE TEMP TABLE seed_qa ON COMMIT DROP AS
SELECT q.id FROM qa_items q
                     JOIN seed_businesses b ON b.id = q.business_id
WHERE (q.qa_key, q.question) IN (VALUES
                                     ('QA-01', '연차는 어떻게 신청하나요?'),
                                     ('QA-02', '아파서 출근이 어려우면 어떻게 하나요?'),
                                     ('QA-03', '비품은 어떻게 신청하나요?'),
                                     ('QA-04', '택배는 어디서 찾나요?'),
                                     ('QA-05', '회의실은 어떻게 예약하나요?'),
                                     ('QA-06', '재택근무 규칙은?'),
                                     ('QA-07', '경조사 지원은 어떻게 받나요?'),
                                     ('QA-08', '교육비 지원 한도는?'),
                                     ('QA-09', '출장은 언제까지 신청하나요?'),
                                     ('QA-10', '법인카드를 쓴 뒤 할 일은?'),
                                     ('QA-10b', '개인 카드로 낸 비용은 어떻게 돌려받나요?'),
                                     ('QA-11', '비밀번호 규칙은?'),
                                     ('QA-12', '와이파이 이름과 비밀번호는?'),
                                     ('QA-13', '주차는 어떻게 하나요?'));

CREATE TEMP TABLE seed_intents ON COMMIT DROP AS
SELECT i.id FROM intents i
                     JOIN seed_businesses b ON b.id = i.business_id
WHERE (i.intent_key, i.name) IN (VALUES
                                     ('annual_leave', '연차 신청'),
                                     ('sick_leave', '병가와 갑작스러운 결근'),
                                     ('supplies', '비품 신청'),
                                     ('parcel', '택배와 우편'),
                                     ('meeting_room', '회의실 예약'),
                                     ('remote_work', '재택근무'),
                                     ('family_event', '경조사'),
                                     ('education_support', '교육비 지원'),
                                     ('business_trip', '출장 신청'),
                                     ('expense', '경비 정산과 법인카드'),
                                     ('password', '비밀번호와 계정'),
                                     ('wifi', '와이파이'),
                                     ('parking', '주차'),
                                     ('privacy', '개인정보 다루기'),
                                     ('my_tasks', '내 할 일 보기'),
                                     ('due_rule', '마감일 당김 규칙'));

CREATE TEMP TABLE seed_documents ON COMMIT DROP AS
SELECT d.id FROM documents d
                     JOIN seed_businesses b ON b.id = d.business_id
WHERE d.title IN ('사내 생활 안내서 (예시)', '출장 및 경비 처리 기준 (예시)', '정보 보안 수칙 (예시)',
                  '운영 업무 안내서 (예시)', '외부 참고 링크 (예시)')
  AND (d.storage_path LIKE 'seed/%' OR d.url = 'https://example.com/guide');

-- 예시 사업의 판 묶음 중 예시 외 문서가 포함된 묶음은 보존한다.
CREATE TEMP TABLE seed_document_families ON COMMIT DROP AS
SELECT family.id FROM document_families family
                      JOIN seed_businesses business ON business.id = family.business_id
WHERE NOT EXISTS (
    SELECT 1 FROM document_family_members member
    WHERE member.family_id = family.id
      AND NOT EXISTS (SELECT 1 FROM seed_documents document WHERE document.id = member.document_id)
);

-- 질문 기록. 시드가 만든 기록은 두 버전 칸이 모두 seed다
CREATE TEMP TABLE seed_question_logs ON COMMIT DROP AS
SELECT l.id FROM question_logs l
WHERE l.business_id IN (SELECT id FROM seed_businesses)
  AND l.model_version = 'seed' AND l.content_version = 'seed';

-- 아래는 참조하는 쪽(자식)부터 지운다. 외래키 순서가 바뀌면 삭제가 막힌다
DELETE FROM question_log_candidates WHERE question_log_id IN (SELECT id FROM seed_question_logs);
DELETE FROM question_logs           WHERE id              IN (SELECT id FROM seed_question_logs);

-- 예시 사용자의 알림과 예시 사업의 알림(users·businesses 외래키보다 먼저)
DELETE FROM notifications WHERE user_id IN (SELECT id FROM seed_users)
                            OR business_id IN (SELECT id FROM seed_businesses);
DELETE FROM alerts           WHERE task_id   IN (SELECT id FROM seed_tasks);
DELETE FROM completion_logs  WHERE task_id   IN (SELECT id FROM seed_tasks);
DELETE FROM task_assignees   WHERE task_id   IN (SELECT id FROM seed_tasks);
DELETE FROM tasks            WHERE id        IN (SELECT id FROM seed_tasks);
DELETE FROM course_assignees WHERE course_id IN (SELECT id FROM seed_courses);
DELETE FROM courses          WHERE id        IN (SELECT id FROM seed_courses);
DELETE FROM task_templates   WHERE id        IN (SELECT id FROM seed_templates);

DELETE FROM intent_examples WHERE intent_id IN (SELECT id FROM seed_intents);
DELETE FROM intents         WHERE id        IN (SELECT id FROM seed_intents);
DELETE FROM qa_items        WHERE id        IN (SELECT id FROM seed_qa);
DELETE FROM document_family_members WHERE family_id IN (SELECT id FROM seed_document_families);
DELETE FROM document_families       WHERE id        IN (SELECT id FROM seed_document_families);
-- 문서는 할 일 템플릿·할 일·Q&A·의도·판 묶음 구성원이 가리키므로 위가 끝난 뒤에 지운다
DELETE FROM documents       WHERE id        IN (SELECT id FROM seed_documents);

DELETE FROM holidays
WHERE (holiday_date, name, source) IN (VALUES
                                           (DATE '2026-01-01', '신정', 'API'),
                                           (DATE '2026-02-16', '설날 연휴', 'API'),
                                           (DATE '2026-02-17', '설날', 'API'),
                                           (DATE '2026-02-18', '설날 연휴', 'API'),
                                           (DATE '2026-03-01', '삼일절', 'API'),
                                           (DATE '2026-03-02', '대체공휴일(삼일절)', 'API'),
                                           (DATE '2026-05-05', '어린이날', 'API'),
                                           (DATE '2026-05-24', '부처님오신날', 'API'),
                                           (DATE '2026-05-25', '대체공휴일(부처님오신날)', 'API'),
                                           (DATE '2026-06-03', '전국동시지방선거', 'API'),
                                           (DATE '2026-06-06', '현충일', 'API'),
                                           (DATE '2026-08-15', '광복절', 'API'),
                                           (DATE '2026-08-17', '대체공휴일(광복절)', 'API'),
                                           (DATE '2026-09-24', '추석 연휴', 'API'),
                                           (DATE '2026-09-25', '추석', 'API'),
                                           (DATE '2026-09-26', '추석 연휴', 'API'),
                                           (DATE '2026-10-03', '개천절', 'API'),
                                           (DATE '2026-10-05', '대체공휴일(개천절)', 'API'),
                                           (DATE '2026-10-09', '한글날', 'API'),
                                           (DATE '2026-12-25', '성탄절', 'API'),
                                           (DATE '2027-01-01', '신정', 'API'),
                                           (DATE '2027-02-05', '설날 연휴', 'API'),
                                           (DATE '2027-02-06', '설날', 'API'),
                                           (DATE '2027-02-07', '설날 연휴', 'API'),
                                           (DATE '2027-02-08', '대체공휴일(설날)', 'API'),
                                           (DATE '2027-03-01', '삼일절', 'API'),
                                           (DATE '2027-04-02', '회사 휴무일(예시)', 'MANUAL'),
                                           (DATE '2027-05-05', '어린이날', 'API'),
                                           (DATE '2027-05-13', '부처님오신날', 'API'),
                                           (DATE '2027-06-06', '현충일', 'API'),
                                           (DATE '2027-08-15', '광복절', 'API'),
                                           (DATE '2027-08-16', '대체공휴일(광복절)', 'API'),
                                           (DATE '2027-09-14', '추석 연휴', 'API'),
                                           (DATE '2027-09-15', '추석', 'API'),
                                           (DATE '2027-09-16', '추석 연휴', 'API'),
                                           (DATE '2027-10-03', '개천절', 'API'),
                                           (DATE '2027-10-04', '대체공휴일(개천절)', 'API'),
                                           (DATE '2027-10-09', '한글날', 'API'),
                                           (DATE '2027-10-11', '대체공휴일(한글날)', 'API'),
                                           (DATE '2027-12-25', '성탄절', 'API'),
                                           (DATE '2027-12-27', '대체공휴일(성탄절)', 'API'));

-- 설정은 updated_by가 사용자를 가리키므로 사용자보다 먼저 지운다
DELETE FROM settings
WHERE (setting_key, setting_value) IN (VALUES
                                           ('allowed_domains', 'example.com'),
                                           ('due_soon_days', '3'),
                                           ('digest_send_time', '09:00'),
                                           ('alert_channel', 'discord'),
                                           ('confidence_threshold', '0.6'));

-- 사용자에게만 딸린 행 먼저. 사용자 행이 이것들보다 늦게 지워져야 외래키에 걸리지 않는다
DELETE FROM signup_applications WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM idempotency_keys    WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM user_roles          WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM user_areas          WHERE user_id IN (SELECT id FROM seed_users);
DELETE FROM users               WHERE id      IN (SELECT id FROM seed_users);

-- 분류는 시드 사업 아래에 있는 것만
DELETE FROM document_types
WHERE business_id IN (SELECT id FROM seed_businesses)
  AND (code, name) IN (VALUES ('DT1', '안내서'), ('DT2', '규정'), ('DT3', '업무 안내'), ('DT4', '외부 링크'),
                              -- 이전 시드(지침·서식·안내문)로 넣은 DB도 지울 수 있게 한다
                              ('DT1', '지침'), ('DT2', '서식'), ('DT3', '안내문'));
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