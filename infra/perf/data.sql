-- 성능 측정용 대용량 예시 데이터(명세 백엔드 추가 미션: 과정 300개, 할 일 2만 건).
-- infra/perf/data.sh load 로 넣는다. 예시 시드(seed/load.sh)가 먼저 들어 있어야 한다.
--
-- 만드는 법: 시드 과정 20개를 15벌 복제해 과정 300개를 만든다.
--   - 날짜는 벌마다 7일씩 민다. 7의 배수라 요일이 같아 주말 당김 결과가 그대로 맞는다.
--   - 할 일은 시드 할 일을 과정마다 3배로 늘린다. 첫 벌은 템플릿 할 일 그대로, 나머지 두 벌은
--     일회성 할 일(template_id 없음)로 넣는다. 과정·템플릿·주기 유일성 제약을 지키면서 건수를 맞추기 위해서다.
--   - 제목·영역·담당자·완료 상태는 시드 행을 그대로 복사한다. 업무 문구를 새로 쓰지 않는다.
-- 외부 키는 'PERF-'로 시작한다. infra/perf/data-clear.sql 이 이 접두어로만 지운다.
-- 알림(alerts)은 만들지 않는다. 시연·운영 DB에 넣으면 다음 날 알림 묶음에 이 할 일이 섞이므로 측정 전용 환경에만 넣는다.

\set ON_ERROR_STOP on
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM courses WHERE external_key = 'C-0001~3') THEN
        RAISE EXCEPTION '예시 시드가 없습니다. seed/load.sh 를 먼저 실행하세요.';
    END IF;
    IF EXISTS (SELECT 1 FROM courses WHERE external_key LIKE 'PERF-%') THEN
        RAISE EXCEPTION '성능 데이터가 이미 있습니다. infra/perf/data.sh clear 뒤에 다시 넣으세요.';
    END IF;
END $$;

-- 새 id를 미리 받아 원본과 짝을 지어 둔다. 담당·이력을 같은 짝으로 복사하기 위해서다.
CREATE TEMP TABLE perf_course_map ON COMMIT DROP AS
SELECT nextval(pg_get_serial_sequence('courses', 'id')) AS new_id, c.id AS src_id, k
FROM courses c
         CROSS JOIN generate_series(1, 15) AS k
WHERE c.external_key NOT LIKE 'PERF-%';

CREATE TEMP TABLE perf_task_map ON COMMIT DROP AS
SELECT nextval(pg_get_serial_sequence('tasks', 'id')) AS new_id, t.id AS src_id, m.new_id AS course_id, m.k, r
FROM tasks t
         JOIN perf_course_map m ON m.src_id = t.course_id
         CROSS JOIN generate_series(1, 3) AS r;

INSERT INTO courses (id, business_id, external_key, name, start_date, end_date, capacity, length_type, org_unit_id)
SELECT m.new_id, c.business_id, 'PERF-' || lpad(m.k::text, 2, '0') || '-' || c.external_key,
       c.name || ' #' || m.k, c.start_date + 7 * m.k, c.end_date + 7 * m.k, c.capacity, c.length_type, c.org_unit_id
FROM perf_course_map m
         JOIN courses c ON c.id = m.src_id;

INSERT INTO course_assignees (course_id, area_id, user_id)
SELECT m.new_id, ca.area_id, ca.user_id
FROM perf_course_map m
         JOIN course_assignees ca ON ca.course_id = m.src_id;

INSERT INTO tasks (id, business_id, course_id, template_id, area_id, title, needs_review, document_id,
                   cycle_no, cycle_start, cycle_end, base_date, offset_days, raw_date, due_date, shift_reasons,
                   status, completed_by, completed_at, reviewed_by, reviewed_at, base_type)
SELECT p.new_id, t.business_id, p.course_id, CASE WHEN p.r = 1 THEN t.template_id END, t.area_id, t.title,
       t.needs_review, t.document_id, t.cycle_no, t.cycle_start + 7 * p.k, t.cycle_end + 7 * p.k,
       t.base_date + 7 * p.k, t.offset_days, t.raw_date + 7 * p.k, t.due_date + 7 * p.k, t.shift_reasons,
       t.status, t.completed_by, t.completed_at + 7 * p.k * interval '1 day',
       t.reviewed_by, t.reviewed_at + 7 * p.k * interval '1 day', t.base_type
FROM perf_task_map p
         JOIN tasks t ON t.id = p.src_id;

INSERT INTO task_assignees (task_id, user_id)
SELECT p.new_id, ta.user_id
FROM perf_task_map p
         JOIN task_assignees ta ON ta.task_id = p.src_id;

-- 리더 홈 처리 기록 피드가 실제와 비슷한 양을 읽도록 완료·확인 이력도 같이 복사한다
INSERT INTO completion_logs (task_id, course_id, action, acted_as, actor_id, memo, raw_date, due_date, created_at)
SELECT p.new_id, p.course_id, l.action, l.acted_as, l.actor_id, l.memo,
       l.raw_date + 7 * p.k, l.due_date + 7 * p.k, l.created_at + 7 * p.k * interval '1 day'
FROM perf_task_map p
         JOIN completion_logs l ON l.task_id = p.src_id;

SELECT (SELECT count(*) FROM courses WHERE external_key LIKE 'PERF-%') AS perf_courses,
       (SELECT count(*) FROM tasks t JOIN courses c ON c.id = t.course_id WHERE c.external_key LIKE 'PERF-%') AS perf_tasks,
       (SELECT count(*) FROM tasks) AS all_tasks;

COMMIT;
ANALYZE courses;
ANALYZE tasks;
ANALYZE task_assignees;
ANALYZE completion_logs;
