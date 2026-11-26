-- infra/perf/data.sql 이 넣은 성능 측정 데이터만 지운다(외부 키 'PERF-'로 시작하는 과정과 딸린 행).
-- 예시 시드와 실제 데이터는 건드리지 않는다. 한 트랜잭션이라 실패하면 아무것도 지우지 않는다.

\set ON_ERROR_STOP on
BEGIN;

CREATE TEMP TABLE perf_courses ON COMMIT DROP AS
SELECT id FROM courses WHERE external_key LIKE 'PERF-%';

CREATE TEMP TABLE perf_tasks ON COMMIT DROP AS
SELECT id FROM tasks WHERE course_id IN (SELECT id FROM perf_courses);

-- 측정 중 앱이 만든 알림·이력도 함께 지운다(외래키 순서: 이력·알림·담당 → 할 일 → 과정 담당 → 과정)
DELETE FROM alerts WHERE task_id IN (SELECT id FROM perf_tasks);
DELETE FROM completion_logs WHERE task_id IN (SELECT id FROM perf_tasks) OR course_id IN (SELECT id FROM perf_courses);
DELETE FROM task_assignees WHERE task_id IN (SELECT id FROM perf_tasks);
DELETE FROM tasks WHERE id IN (SELECT id FROM perf_tasks);
DELETE FROM course_assignees WHERE course_id IN (SELECT id FROM perf_courses);
DELETE FROM courses WHERE id IN (SELECT id FROM perf_courses);

SELECT (SELECT count(*) FROM courses WHERE external_key LIKE 'PERF-%') AS perf_courses_left;

COMMIT;
