import { useState } from 'react';
import { Button } from 'antd';
import type { Task, TaskMutation } from '../tasks/types.ts';
import { DeadlineAdjustmentTooltip } from '../tasks/DeadlineAdjustmentTooltip.tsx';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import arrowRight from '../../shared/layout/assets/arrow-right.svg';
import taskEdit from '../tasks/assets/task-edit.svg';
import taskChevron from '../tasks/assets/task-chevron.svg';

export function AssigneePriorityTasks({
  tasks,
  onComplete,
  onOpenTask,
  onViewAll,
}: {
  tasks: Task[];
  onComplete?: TaskMutation;
  onOpenTask?: (id: string) => void;
  onViewAll: () => void;
}) {
  const [detailId, setDetailId] = useState<string | null>(null);
  return (
    <section
      className="min-w-0 rounded-(--ds-radius-card) bg-(--ds-workspaceSurface) p-6 sm:max-[1100px]:col-start-2 sm:max-[1100px]:row-start-2 max-sm:order-2 max-sm:p-5 shadow-(--ds-shadow) min-[1401px]:min-h-80.5"
      aria-labelledby="assignee-priority-title"
    >
      <header className="mb-3 flex min-h-6.75 flex-wrap items-center justify-between gap-2">
        <h2 id="assignee-priority-title" className="m-0 text-lg font-bold">
          오늘 마감 업무
        </h2>
        <button
          type="button"
          className="flex items-center gap-1 border-0 bg-transparent p-0 text-xs font-semibold text-(--ds-link)"
          onClick={onViewAll}
        >
          업무 전체 확인
          <img src={arrowRight} alt="" />
        </button>
      </header>
      {tasks.length ? (
        tasks.slice(0, 3).map((task, index) => (
          <div
            className={`relative flex w-full items-center justify-between gap-3 border-0 border-solid border-(--ds-border) bg-transparent p-3 text-left text-(--ds-text) hover:bg-(--ds-subtle) ${index ? 'border-t' : ''}`}
            key={task.id}
          >
            <button
              type="button"
              aria-label={task.title}
              className="absolute inset-0 w-full rounded border-0 bg-transparent p-0"
              onClick={() => (onOpenTask ?? setDetailId)(task.id)}
            />
            <img src={taskEdit} alt="" />
            <span className="min-w-0 flex-1">
              <strong className="block truncate text-sm leading-5">{task.title}</strong>
              <span className="mt-1 block text-[11px] leading-4.25 text-(--ds-muted)">{task.course}</span>
            </span>
            <DeadlineAdjustmentTooltip task={task} />
            <span className="shrink-0 rounded px-2 py-1 text-xs font-bold text-(--ds-deadlineText) bg-(--ds-deadlineBg)">
              오늘 마감
            </span>
            <img src={taskChevron} alt="" />
          </div>
        ))
      ) : (
        <div className="rounded-lg bg-(--ds-subtle) px-3 py-4 text-center text-sm text-(--ds-secondary) sm:py-6">
          오늘 마감인 업무가 없습니다.
        </div>
      )}
      {tasks.length > 0 && (
        <Button className="h-9! rounded-md! text-xs!" block onClick={onViewAll}>
          더보기⌄
        </Button>
      )}
      <TaskDetailDialog
        assignee
        task={tasks.find((task) => task.id === detailId)}
        onClose={() => setDetailId(null)}
        onComplete={onComplete}
      />
    </section>
  );
}
