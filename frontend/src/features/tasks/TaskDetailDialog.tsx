import { taskUi } from './taskUi.ts';
import { deadlineAdjustment } from './taskOverview.ts';
import { formatTaskDate } from './taskDates.ts';
import { isCompleted, taskStatusLabel } from './taskStatus.ts';
import type { Task, TaskMutation } from './types.ts';
import { useRef, useState } from 'react';
import { Alert, Button, Checkbox, Input, Modal } from 'antd';
import { StatusTag } from '../../shared/design-system/index.ts';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import { TaskCancelDialog } from './TaskCancelDialog.tsx';
import { TaskHistory } from './TaskHistory.tsx';
import infoIcon from './assets/task-detail-info.svg';
import closeIcon from './assets/task-detail-close.svg';


function scheduleChangeLabel(task: Task & { scheduleChange: NonNullable<Task['scheduleChange']> }) {
  const { previousDueDate, latestDeadline } = task.scheduleChange;
  if (task.dueDate !== latestDeadline.dueDate) {
    return `과정 일정이 변경됐습니다. 완료 당시 마감(${formatTaskDate(task.dueDate)})은 유지되며, 완료를 취소하면 새 마감(${formatTaskDate(latestDeadline.dueDate)})이 적용됩니다.`;
  }
  return `과정 일정 변경으로 마감이 ${formatTaskDate(previousDueDate)}에서 ${formatTaskDate(latestDeadline.dueDate)}로 변경됐습니다.`;
}

export function TaskDetailDialog({ task, onClose, onComplete, onCancelComplete, focusCompletion }: { task?: Task | null; onClose: () => void; onComplete?: TaskMutation; onCancelComplete?: TaskMutation; focusCompletion?: boolean }) {
  const { getContainer } = useDesignSystem();
  const [cancelling, setCancelling] = useState(false);
  const [checked, setChecked] = useState(false);
  const [memo, setMemo] = useState('');
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const completion = useRef<HTMLElement>(null);
  const running = useRef(false);
  const canComplete = task && onComplete && task.permissions?.canComplete !== false && !isCompleted(task);
  function close() {
    if (running.current) return;
    setChecked(false); setMemo(''); setFailed(false); onClose();
  }
  async function submit() {
    if (!checked || !canComplete || running.current || memo.length > 1000) return;
    running.current = true; setBusy(true); setFailed(false);
    try {
      await onComplete(task, memo);
      running.current = false;
      close();
    } catch { setFailed(true); }
    finally { running.current = false; setBusy(false); }
  }
  if (cancelling && task && onCancelComplete) return <TaskCancelDialog task={task} onConfirm={onCancelComplete} onClose={done => { setCancelling(false); if (done) close(); }} />;
  return <Modal open={Boolean(task)} title={focusCompletion ? '완료 제출' : '할 일 상세'} onCancel={close}
    afterOpenChange={open => { if (open && focusCompletion) completion.current?.focus(); }} width={640}
    closable={!busy} mask={{ closable: !busy }} keyboard={!busy}
    centered getContainer={getContainer} className={taskUi.taskDetailDialog} closeIcon={<img src={closeIcon} alt="" />}
    footer={<><Button onClick={close} disabled={busy}>닫기</Button>{onCancelComplete && task && task.permissions?.canCancel !== false && isCompleted(task) && <Button danger onClick={() => setCancelling(true)}>완료 취소</Button>}{canComplete && <Button type="primary" onClick={submit} loading={busy} disabled={!checked}>완료 및 메모 제출</Button>}</>}>
    {task && <div className={taskUi.taskDetailContent}>
      <p className={taskUi.taskDetailMuted}>{task.course} / {task.area}</p>
      <div className={taskUi.taskDetailStatus}>
        <StatusTag tone={task.tone ?? (task.overdue ? 'danger' : 'warning')}>{taskStatusLabel(task.status)}</StatusTag>
      </div>
      <div className={taskUi.taskDetailHeading}>
        <h3>{task.title}</h3>
        {task.description && <p className={taskUi.taskDetailMuted}>{task.description}</p>}
      </div>
      <dl className={taskUi.taskDetailFields}>
        <div><dt>담당자</dt><dd>{task.assigneeName ?? task.delegate ?? '담당자 정보 없음'}{task.delegate && ' · 대리 업무'}</dd></div>
        <div><dt>마감일</dt><dd>{task.dueDate ? <time dateTime={task.dueDate}>{formatTaskDate(task.dueDate)}</time> : '마감 없음'}</dd></div>
      </dl>
      {deadlineAdjustment(task) && <p className={taskUi.taskDetailNotice}><img src={infoIcon} alt="" />{deadlineAdjustment(task)}</p>}
      {task.scheduleChange && <p className={taskUi.taskDetailNotice}><img src={infoIcon} alt="" />{scheduleChangeLabel({ ...task, scheduleChange: task.scheduleChange })}</p>}
      <details className={taskUi.taskDetailDeadline} aria-label="마감 계산 근거">
        <summary className="cursor-pointer text-sm font-semibold">마감 계산 근거</summary>
        {task.dueDate ? <dl className={taskUi.taskDetailFields}>
          <div><dt>기준일</dt><dd>{formatTaskDate(task.baseDate, '정보 없음')}</dd></div>
          <div><dt>기한 계산</dt><dd>{typeof task.offset === 'number' && Number.isInteger(task.offset) ? task.offset === 0 ? '기준일 당일' : `기준일로부터 ${Math.abs(task.offset)}일 ${task.offset > 0 ? '후' : '전'}` : '정보 없음'}</dd></div>
          <div><dt>원래 기한</dt><dd>{formatTaskDate(task.rawDate, '정보 없음')}</dd></div>
          <div><dt>영업일 마감</dt><dd>{task.dueDate ? formatTaskDate(task.dueDate) : '마감 없음'}</dd></div>
        </dl> : <p className={taskUi.taskDetailMuted}>마감일이 없는 업무입니다.</p>}
      </details>
      {canComplete && <section ref={completion} tabIndex={-1} className={taskUi.taskCompletion} aria-label="완료 제출">
        <Checkbox checked={checked} disabled={busy} onChange={event => setChecked(event.target.checked)}>업무를 완료했습니다</Checkbox>
        <label htmlFor="task-completion-memo">제출 메모</label>
        <Input.TextArea id="task-completion-memo" value={memo} onChange={event => setMemo(event.target.value)} disabled={busy} maxLength={1000} showCount rows={4} />
        <p className={taskUi.taskDetailMuted}>제출 메모는 리더의 활동 피드에 공유됩니다.</p>
        {failed && <Alert type="error" title="제출하지 못했습니다. 입력 내용을 확인하고 다시 시도해 주세요." showIcon />}
      </section>}
      <TaskHistory logs={task.logs} />
    </div>}
  </Modal>;
}
