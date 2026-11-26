import { formatTaskTimestamp } from '../tasks/taskDates.ts';
import type { TaskLog } from '../tasks/types.ts';
import { useState } from 'react';
import { Card, Segmented } from 'antd';
import { FeedbackState } from '../../shared/design-system/index.ts';

const actionLabels = { COMPLETE: '완료 제출', CANCEL: '완료 취소', REVIEW: '리더 확인' };
const filters = [
  { label: '전체', value: 'all' },
  { label: '완료', value: 'complete' },
  { label: '메모', value: 'memo' },
];

export function LeaderActivityFeed({ records }: { records: (TaskLog & { taskTitle: string; courseName: string })[] }) {
  const [filter, setFilter] = useState('all');
  const visible = records
    .filter((record) => {
      if (filter === 'complete') return record.action === 'COMPLETE';
      if (filter === 'memo') return Boolean(record.memo?.trim());
      return true;
    })
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));

  return (
    <Card
      className="leader-activity-feed mt-5 min-w-0 [&_ol]:mt-4 [&_ol]:mb-0 [&_ol]:list-none [&_ol]:p-0 [&_li]:grid [&_li]:gap-1.5 [&_li]:border-0 [&_li]:border-t [&_li]:border-solid [&_li]:border-(--ds-border) [&_li]:py-3 [&_p]:m-0 [&_time]:text-xs [&_time]:text-(--ds-secondary)"
      title="처리 기록 피드"
    >
      <Segmented aria-label="처리 기록 필터" options={filters} value={filter} onChange={setFilter} />
      {visible.length ? (
        <ol>
          {visible.map((record) => (
            <li key={record.id}>
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <strong>{record.actor?.name ?? '처리자 정보 없음'}</strong>
                <time dateTime={record.createdAt}>{formatTaskTimestamp(record.createdAt)}</time>
              </div>
              <p>
                <strong>
                  {record.taskTitle} · {actionLabels[record.action]}
                </strong>
              </p>
              <p className="ds-muted">{record.courseName}</p>
              {record.memo?.trim() && (
                <p className="leader-activity-memo whitespace-pre-wrap wrap-anywhere">{record.memo}</p>
              )}
            </li>
          ))}
        </ol>
      ) : (
        <FeedbackState state="empty" title="표시할 처리 기록이 없습니다." />
      )}
    </Card>
  );
}
