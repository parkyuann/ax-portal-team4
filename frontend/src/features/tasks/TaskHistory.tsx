import { taskUi } from './taskUi.ts';
import { formatTaskDate, formatTaskTimestamp } from './taskDates.ts';
import type { TaskLog } from './types.ts';
const actionLabels = { COMPLETE: '완료 제출', CANCEL: '완료 취소', REVIEW: '리더 확인' };

export function TaskHistory({ logs = [] }: { logs?: TaskLog[] }) {
  return <section className={taskUi.taskHistory} aria-label="처리 이력">
    <h4>처리 이력</h4>
    {logs.length ? <ol>
      {logs.map(log => <li key={log.id}>
        <div className={taskUi.taskHistoryHeading}>
          <strong>{actionLabels[log.action] ?? '처리 기록'}</strong>
          <span className={taskUi.taskDetailMuted}>{log.actor?.name ?? '담당자 정보 없음'}</span>
          <time className={taskUi.taskDetailMuted} dateTime={log.createdAt}>{formatTaskTimestamp(log.createdAt)} (한국 시간)</time>
        </div>
        {log.memo && <p className={taskUi.taskHistoryMemo}>{log.memo}</p>}
        {log.action === 'COMPLETE' && <>
          <p className={taskUi.taskDetailMuted}>완료 당시 원래 기한: {formatTaskDate(log.rawDate)} · 영업일 마감: {formatTaskDate(log.dueDate)}</p>
          {log.reviewedAt && <p className={taskUi.taskDetailMuted}>리더 확인: {formatTaskTimestamp(log.reviewedAt)} (한국 시간)</p>}
        </>}
      </li>)}
    </ol> : <p className={taskUi.taskDetailMuted}>처리 이력이 없습니다.</p>}
  </section>;
}
