import { formatTaskTimestamp } from '../tasks/taskDates.ts';
import type { Task, TaskListProps } from '../tasks/types.ts';
import { useState } from 'react';
import { Alert, Button, Card, Input, Select } from 'antd';
import { ConfirmDialog, FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';


export type ReviewSubmission = (task: Task) => void | 'already-reviewed' | Promise<void | 'already-reviewed'>;

export function LeaderPendingSubmissions({ tasks, onReview, onViewAll, showFilters = false, state = 'ready', onRetry }: TaskListProps & { onReview?: ReviewSubmission; onViewAll?: () => void; showFilters?: boolean }) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [reviewId, setReviewId] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [course, setCourse] = useState<string | undefined>(undefined);
  const [reviewConflict, setReviewConflict] = useState(false);
  const pending = tasks.filter(task => task.status === '승인 대기')
    .map(task => ({ task, submission: task.logs?.find(log => log.action === 'COMPLETE') }))
    .sort((a, b) => (Date.parse(b.submission?.createdAt ?? '') || 0) - (Date.parse(a.submission?.createdAt ?? '') || 0));
  const selected = pending.find(({ task }) => task.id === selectedId)?.task;
  const review = pending.find(({ task }) => task.id === reviewId)?.task;
  async function confirmReview() {
    if (!review || !onReview) return;
    setReviewConflict(false);
    const result = await onReview(review);
    setReviewId(null);
    setReviewConflict(result === 'already-reviewed');
  }
  const keyword = query.trim().toLocaleLowerCase();
  const visible = showFilters ? pending.filter(({ task, submission }) => {
    if (course && task.course !== course) return false;
    return !keyword || [task.title, task.course, submission?.actor?.name ?? task.assigneeName]
      .some(value => value?.toLocaleLowerCase().includes(keyword));
  }) : pending;

  if (state === 'loading') return <FeedbackState state="loading" title="리더 확인 대기 목록을 불러오는 중입니다." />;
  if (state === 'error') return <FeedbackState state="error" title="리더 확인 대기 목록을 불러오지 못했습니다."
    description="잠시 후 다시 시도해 주세요." onRetry={onRetry} />;

  return <Card className="leader-pending-submissions mt-5" title="리더 확인이 필요한 제출 메모"
    extra={onViewAll && <Button type="link" onClick={onViewAll}>완료 확인 전체 보기 →</Button>}>
    {reviewConflict && <Alert className="mb-4" type="warning" showIcon closable
      title="다른 리더가 이미 확인한 업무입니다." description="최신 처리 상태를 목록에 반영했습니다."
      onClose={() => setReviewConflict(false)} />}
    {showFilters && <div className="mb-4 grid grid-cols-[repeat(auto-fit,minmax(min(100%,220px),1fr))] gap-3">
      <Input aria-label="업무·과정·제출자 검색" placeholder="업무·과정·제출자 검색" allowClear maxLength={200}
        value={query} onChange={event => setQuery(event.target.value)} />
      <Select aria-label="과정 필터" placeholder="전체 과정" allowClear value={course} onChange={setCourse}
        options={[...new Set(tasks.map(task => task.course))].map(value => ({ label: value, value }))} />
    </div>}
    {visible.length ? <>
      <StatusTag tone="warning" lightProgress>리더 확인 대기 {pending.length}건</StatusTag>
      {showFilters && <span className="leader-pending-result ds-muted ms-2 text-xs" role="status">{visible.length}건 표시</span>}
      <ul className="leader-pending-list mt-3 mb-0 list-none p-0 [&_li]:grid [&_li]:gap-2 [&_li]:border-0 [&_li]:border-t [&_li]:border-solid [&_li]:border-(--ds-border) [&_li]:py-3 [&_time]:ms-2 [&_time]:text-xs [&_time]:text-(--ds-secondary) [&_.ant-btn-link]:px-0 [&_p]:m-0">
        {visible.map(({ task, submission }) => <li key={task.id}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <strong>{submission?.actor?.name ?? task.assigneeName ?? '제출자 정보 없음'}</strong>
              {submission?.createdAt && <time dateTime={submission.createdAt}>{formatTaskTimestamp(submission.createdAt)} 제출</time>}
            </div>
            <div>
              <Button type="link" onClick={() => setSelectedId(task.id)} aria-label={`${task.title} 제출 상세 보기`}>상세 보기 →</Button>
              {onReview && submission && (task.permissions?.canReview === false || task.needsReview === false
                ? <span className="ds-muted">리더 확인을 할 수 없는 업무입니다.</span>
                : <Button onClick={() => setReviewId(task.id)} aria-label={`${task.title} 리더 확인`}>리더 확인</Button>)}
            </div>
          </div>
          <p><strong>{task.title}</strong> <span className="ds-muted">{task.course}</span></p>
          <p className="leader-pending-memo whitespace-pre-wrap wrap-anywhere rounded-md bg-(--ds-subtle) p-2.5">{submission?.memo?.trim() || '제출 메모 없음'}</p>
        </li>)}
      </ul>
    </> : <FeedbackState state="empty" title={pending.length ? '검색·필터 조건에 맞는 제출이 없습니다.' : '리더 확인 대기 중인 제출이 없습니다.'} />}
    <TaskDetailDialog task={selected} onClose={() => setSelectedId(null)} />
    <ConfirmDialog open={Boolean(review)} title="완료 제출을 확인할까요?" confirmLabel="리더 확인"
      onCancel={() => setReviewId(null)} onConfirm={confirmReview}>
      {review?.title}
    </ConfirmDialog>
  </Card>;
}
