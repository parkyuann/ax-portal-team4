-- 할 일에 기준 종류(base_type)를 복사해 둔다.
--
-- 과정 기간이 바뀌면 할 일마다 새 기준일을 찾아야 한다. 그런데 템플릿의 현재
-- base_type을 읽으면 "템플릿을 고쳐도 이미 만든 할 일은 바뀌지 않는다"(명세 TPL04)를
-- 깬다. title, needs_review, document_id, offset_days와 같은 이유로 생성 시점 값을
-- 복사해 둔다.
--
-- cycle_no로는 주기 할 일만 갈린다. cycle_no = 0인 할 일이 START였는지 END였는지는
-- 이 컬럼이 없으면 알 수 없다.

ALTER TABLE tasks ADD COLUMN base_type varchar(20);

-- 템플릿으로 만든 할 일은 템플릿에서 가져온다
UPDATE tasks t
   SET base_type = tt.base_type
  FROM task_templates tt
 WHERE t.template_id = tt.id
   AND t.base_type IS NULL;

-- 일회성 할 일(F29)은 템플릿이 없어 남은 값으로 되짚는다.
-- 이 마이그레이션을 적용하는 시점에 tasks가 비어 있으면 아무 행도 바뀌지 않는다
UPDATE tasks
   SET base_type = CASE
       WHEN cycle_no > 0     THEN 'CYCLE_END'
       WHEN due_date IS NULL THEN 'ALWAYS'
       ELSE 'START'
   END
 WHERE base_type IS NULL;

ALTER TABLE tasks ALTER COLUMN base_type SET NOT NULL;

ALTER TABLE tasks ADD CONSTRAINT ck_tasks_base_type
  CHECK (base_type IN ('START', 'END', 'CYCLE_END', 'ALWAYS'));
