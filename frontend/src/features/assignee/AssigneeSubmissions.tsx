import type { Task } from '../tasks/types.ts';
import { Button, Card } from 'antd';
import { StatusTag } from '../../shared/design-system/index.ts';
import './assignee-submissions.css';

export function AssigneeSubmissions({ tasks, onViewCompleted }: { tasks: Task[]; onViewCompleted: () => void }) {
  const pending = tasks.filter(task => task.status === '승인 대기');
  const reviewed = tasks.filter(task => task.status === '완료 · 승인');
  const awaitingReview = pending.at(-1);

  return <Card className="assignee-submissions">
    <section aria-labelledby="assignee-submissions-title">
      <h2 id="assignee-submissions-title">나의 제출 현황</h2>
      <p className="submission-total"><span className="ds-muted">배정 업무</span><strong>{tasks.length}건</strong></p>
      <p className="submission-counts ds-muted">미제출 {tasks.length - pending.length - reviewed.length}건 · 리더 확인 대기 {pending.length}건 · 리더 확인 완료 {reviewed.length}건</p>
      {awaitingReview ? <div className="submission-highlight">
        <StatusTag tone="warning">리더 확인 대기</StatusTag>
        <strong>{awaitingReview.title}</strong>
        <span className="ds-muted">{awaitingReview.course} · {awaitingReview.delegate ? `${awaitingReview.delegate} 님의 대리 업무` : '본인'}</span>
      </div> : <p className="ds-muted">리더 검토를 기다리는 업무가 없습니다.</p>}
      <Button type="link" onClick={onViewCompleted}>제출 내용 확인 →</Button>
    </section>
  </Card>;
}
