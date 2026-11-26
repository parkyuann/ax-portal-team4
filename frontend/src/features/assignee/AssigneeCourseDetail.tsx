import { useEffect, useState } from 'react';
import { Pagination } from 'antd';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { formatTaskDate } from '../tasks/taskDates.ts';
import { isProgressStatus, taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task } from '../tasks/types.ts';
import { assigneeApi, assigneeTaskView } from './assigneeApi.ts';
import type { AssigneeCourse } from './assigneeApi.ts';
import { type Page } from '../../shared/api/page.ts';
import { type TaskDto } from '../tasks/taskApi.ts';

export function AssigneeCourseTaskRows({ tasks, onOpenTask }: { tasks: Task[]; onOpenTask: (id: string) => void }) {
  if (!tasks.length) return <FeedbackState state="empty" description="이 과정에서 표시할 업무가 없습니다." />;
  return tasks.map((task) => (
    <button
      key={task.id}
      type="button"
      className="flex w-full items-center justify-between gap-3 border-0 border-t border-solid border-(--ds-border) bg-transparent p-3 text-left text-(--ds-text) hover:bg-(--ds-subtle)"
      onClick={() => onOpenTask(task.id)}
    >
      <strong className="text-sm">{task.title}</strong>
      <time
        className={task.overdue ? 'text-(--ds-danger)' : 'text-(--ds-secondary)'}
        dateTime={task.dueDate ?? undefined}
      >
        {formatTaskDate(task.dueDate)}
      </time>
      <StatusTag
        lightProgress={isProgressStatus(task.status)}
        tone={task.tone}
        todayDeadline={task.status === '오늘 마감'}
      >
        {taskStatusLabel(task.status)}
      </StatusTag>
    </button>
  ));
}

export function AssigneeCourseDetail({
  courseId,
  revision,
  today,
  areas,
  onOpenTask,
}: {
  courseId: string;
  revision: number;
  today: string;
  areas: ReadonlyMap<string, string>;
  onOpenTask: (id: string) => void;
}) {
  const [page, setPage] = useState(1);
  const [retry, setRetry] = useState(0);
  const requestKey = `${courseId}:${revision}:${page}:${retry}`;
  const [result, setResult] = useState<
    { key: string; course: AssigneeCourse; tasks: Page<TaskDto> } | { key: string; error: string }
  >();

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    Promise.all([assigneeApi.course(courseId, signal), assigneeApi.courseTasks(courseId, page, signal)])
      .then(([detail, tasks]) => {
        if (signal.aborted) return;
        const lastPage = Math.max(1, tasks.totalPages);
        if (page > lastPage) {
          setPage(lastPage);
          return;
        }
        setResult({ key: requestKey, course: detail, tasks });
      })
      .catch((error) => {
        if (!signal.aborted) setResult({ key: requestKey, error: error.message });
      });
    return () => controller.abort();
  }, [courseId, page, requestKey]);

  const current = result?.key === requestKey ? result : undefined;
  if (!current) return <FeedbackState state="loading" title="과정 상세를 불러오는 중입니다." />;
  if ('error' in current)
    return (
      <FeedbackState
        state="error"
        title="과정 상세를 불러오지 못했습니다."
        description={current.error}
        onRetry={() => setRetry((value) => value + 1)}
      />
    );

  const { items, size, totalElements } = current.tasks;
  const { course } = current;
  const tasks = items.map((task) => assigneeTaskView({ task, logs: [] }, today, areas));
  return (
    <>
      <p className="mb-3 text-sm text-(--ds-secondary)">
        <strong>{course.name}</strong> · {course.startDate} ~ {course.endDate}
      </p>
      <AssigneeCourseTaskRows tasks={tasks} onOpenTask={onOpenTask} />
      {totalElements > size && (
        <Pagination
          className="mt-3"
          current={page}
          pageSize={size}
          total={totalElements}
          onChange={setPage}
          showSizeChanger={false}
        />
      )}
    </>
  );
}
