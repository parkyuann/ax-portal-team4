import { isCompleted, isLeaderConfirmed } from '../tasks/taskStatus.ts';
import type { Task } from '../tasks/types.ts';
import { Button, Card } from 'antd';

export function AssigneeSubmissions({ tasks, onViewCompleted }: { tasks: Task[]; onViewCompleted: () => void }) {
  const pending = tasks.filter((task) => task.status === '승인 대기');
  const reviewed = tasks.filter(isLeaderConfirmed);

  return (
    <Card className="assignee-submissions min-h-[266px]! border-0! rounded-(--ds-radius-card) bg-(--ds-workspaceSurface)! [&_.ant-card-body]:p-6! [&_section]:grid [&_section]:gap-4 [&_h2]:m-0 [&_h2]:text-lg [&_h2]:leading-[27px] [&_p]:m-0 [&_.ant-btn-link]:justify-self-end [&_.ant-btn-link]:px-0">
      <section aria-labelledby="assignee-submissions-title">
        <h2 id="assignee-submissions-title">나의 제출 현황</h2>
        <p className="submission-total flex justify-between">
          <span className="ds-muted">배정 업무</span>
          <strong>{tasks.length}건</strong>
        </p>
        {[
          ['미완료', tasks.filter((task) => !isCompleted(task)).length],
          ['리더 확인 대기', pending.length],
          ['리더 확인 완료', reviewed.length],
        ].map(([label, count]) => (
          <p key={label} className="flex justify-between gap-3">
            <span className="ds-muted">{label}</span>
            <strong>{count}건</strong>
          </p>
        ))}
        <Button className="h-5! text-xs!" type="link" onClick={onViewCompleted}>
          제출 내용 확인 →
        </Button>
      </section>
    </Card>
  );
}
