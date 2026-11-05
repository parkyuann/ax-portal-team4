import { formatTaskDate } from '../tasks/taskDates.ts';
import { isCompleted, taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task, TaskMutation } from '../tasks/types.ts';
import { useState } from 'react';
import { Button, Card } from 'antd';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import deadlineHelp from '../tasks/assets/deadline-help.svg';
import './assignee-priority-tasks.css';

export function AssigneePriorityTasks({ tasks, onComplete }: { tasks: Task[]; onComplete: TaskMutation }) {
  const [detail, setDetail] = useState<{ task: Task; focusCompletion: boolean } | null>(null);

  return <section className="priority-tasks" aria-labelledby="priority-tasks-title">
    <header className="priority-tasks-row">
      <h2 id="priority-tasks-title">오늘 먼저 처리할 업무</h2>
      <span className="ds-muted">긴급 업무만 별도 표시 · 전체 목록 정렬과 무관</span>
    </header>
    {tasks.length ? <div className="priority-tasks-grid">
      {tasks.map(task => <Card key={task.id} className="priority-task" data-overdue={task.overdue}>
        <div className="priority-tasks-row">
          <StatusTag tone={task.overdue ? 'danger' : 'warning'}>{taskStatusLabel(task.status)}</StatusTag>
          <time dateTime={task.dueDate ?? undefined}>{formatTaskDate(task.dueDate)}</time>
        </div>
        <div>
          <h3>{task.title}</h3>
          <p className="ds-muted">{task.course} · {task.area} · {task.delegate ? `대리: ${task.delegate}` : '본인'}</p>
        </div>
        <div className="priority-tasks-row">
          <Button type="link" onClick={() => setDetail({ task, focusCompletion: false })}>상세 보기 →</Button>
          {task.permissions?.canComplete !== false && !isCompleted(task) && <Button type={task.overdue ? 'default' : 'primary'} onClick={() => setDetail({ task, focusCompletion: true })}>완료 제출</Button>}
        </div>
      </Card>)}
    </div> : <FeedbackState state="empty" description="오늘 먼저 처리할 업무가 없습니다." />}
    {tasks.filter(task => task.shiftReason).map(task => (
      <p key={task.id} className="priority-task-note"><img src={deadlineHelp} alt="" />{task.title}: {task.shiftReason}</p>
    ))}
    <TaskDetailDialog task={detail?.task} focusCompletion={detail?.focusCompletion} onClose={() => setDetail(null)} onComplete={detail?.focusCompletion ? onComplete : undefined} />
  </section>;
}
