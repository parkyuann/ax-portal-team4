import { taskUi } from './taskUi.ts';
import { taskStatusLabel } from './taskStatus.ts';
import type { Task, TaskMutation } from './types.ts';
import { useRef, useState } from 'react';
import { Alert, Input, Modal } from 'antd';
import { StatusTag, useDesignSystem } from '../../shared/design-system/index.ts';
import { TaskHistory } from './TaskHistory.tsx';
import closeIcon from './assets/task-detail-close.svg';
import alertIcon from './assets/task-cancel-alert.svg';
import historyIcon from './assets/task-cancel-history.svg';

export function TaskCancelDialog({ task, onClose, onConfirm }: { task: Task; onClose: (done: boolean) => void; onConfirm: TaskMutation }) {
  const { getContainer } = useDesignSystem();
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const running = useRef(false);
  async function confirm() {
    if (running.current || !reason.trim() || reason.length > 1000) return;
    running.current = true; setBusy(true); setFailed(false);
    try { await onConfirm(task, reason.trim()); onClose(true); }
    catch { setFailed(true); }
    finally { running.current = false; setBusy(false); }
  }
  return <Modal open title="완료 처리를 취소할까요?" width={580} centered className={taskUi.taskDetailDialog}
    getContainer={getContainer} closeIcon={<img src={closeIcon} alt="" />}
    onCancel={() => { if (!running.current) onClose(false); }} onOk={confirm}
    okText="완료 취소" cancelText="돌아가기" okButtonProps={{ danger: true, disabled: !reason.trim() }}
    confirmLoading={busy} cancelButtonProps={{ disabled: busy }} closable={!busy} keyboard={!busy} mask={{ closable: !busy }}>
    <div className={taskUi.taskDetailContent}>
      <p className={taskUi.taskDetailMuted}>{task.title} · {task.course}</p>
      <div><StatusTag tone={task.tone}>{taskStatusLabel(task.status)}</StatusTag></div>
      <p className={taskUi.taskCancelWarning}><img src={alertIcon} alt="" />완료를 취소하면 리더 확인도 해제됩니다. 다시 완료 제출 후 리더 확인이 필요합니다.</p>
      <div className={taskUi.taskCompletion}>
        <label htmlFor="task-cancel-reason">취소 사유 (필수)</label>
        <Input.TextArea id="task-cancel-reason" value={reason} onChange={event => setReason(event.target.value)} rows={3} maxLength={1000} showCount disabled={busy} aria-required="true" />
      </div>
      <div className={taskUi.taskCancelHistory}>
        <p><img src={historyIcon} alt="" /><strong>기존 메모와 리더 확인 이력은 삭제되지 않습니다</strong></p>
        <TaskHistory logs={task.logs} />
      </div>
      {failed && <Alert type="error" title="취소하지 못했습니다. 다시 시도해 주세요." showIcon />}
    </div>
  </Modal>;
}
