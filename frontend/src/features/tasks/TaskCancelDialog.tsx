import { taskUi } from './taskUi.ts';
import { taskStatusLabel } from './taskStatus.ts';
import type { Task, TaskMutation } from './types.ts';
import { useRef, useState } from 'react';
import { Alert, Button, Input, Modal } from 'antd';
import { StatusTag, useDesignSystem } from '../../shared/design-system/index.ts';
import { TaskHistory } from './TaskHistory.tsx';
import closeIcon from './assets/task-detail-close.svg';
import alertIcon from './assets/task-cancel-alert.svg';
import historyIcon from './assets/task-cancel-history.svg';
import assigneeAlertIcon from './assets/task-assignee-cancel-alert.svg';
import assigneeHistoryIcon from './assets/task-assignee-cancel-history.svg';
import { AssigneeTaskModalTitle } from './AssigneeTaskModalTitle.tsx';

export function TaskCancelDialog({
  task,
  onClose,
  onConfirm,
  assignee = false,
}: {
  task: Task;
  onClose: (done: boolean) => void;
  onConfirm: TaskMutation;
  assignee?: boolean;
}) {
  const { getContainer } = useDesignSystem();
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState<string>();
  const running = useRef(false);
  const title = '완료 처리를 취소할까요?';
  const disabled = !reason.trim() || task.permissions?.canCancel === false;
  const reviewer = task.reviewedAt && task.logs?.findLast((log) => log.action === 'REVIEW')?.actor?.name;
  function back() {
    if (!running.current) onClose(false);
  }
  async function confirm() {
    if (running.current || disabled || reason.length > 1000) return;
    running.current = true;
    setBusy(true);
    setFailed(undefined);
    try {
      await onConfirm(task, reason.trim());
      onClose(true);
    } catch (err) {
      setFailed(err instanceof Error ? err.message : '취소하지 못했습니다. 다시 시도해 주세요.');
    } finally {
      running.current = false;
      setBusy(false);
    }
  }
  return (
    <Modal
      open
      title={assignee ? <AssigneeTaskModalTitle title={title} onBack={back} busy={busy} /> : title}
      width={580}
      centered
      className={assignee ? taskUi.assigneeDialog : taskUi.taskDetailDialog}
      getContainer={getContainer}
      closeIcon={<img src={closeIcon} alt="" />}
      onCancel={back}
      onOk={confirm}
      okText="완료 취소"
      cancelText="돌아가기"
      okButtonProps={{ danger: true, disabled }}
      footer={
        assignee ? (
          <div className={taskUi.assigneeFooter}>
            <Button className="w-16" onClick={back} disabled={busy}>
              아니오
            </Button>
            <Button danger className="min-w-19.75" onClick={confirm} disabled={disabled} loading={busy}>
              완료 취소
            </Button>
          </div>
        ) : undefined
      }
      confirmLoading={busy}
      cancelButtonProps={{ disabled: busy }}
      closable={!assignee && !busy}
      keyboard={!busy}
      mask={{ closable: !busy }}
    >
      <div className={taskUi.taskDetailContent}>
        <p className={assignee ? 'text-[13px] text-(--ds-secondary)' : taskUi.taskDetailMuted}>
          {task.title} · {task.course}
        </p>
        <div>
          <StatusTag tone={assignee ? 'success' : task.tone}>
            {assignee ? '완료' : taskStatusLabel(task.status)}
          </StatusTag>
        </div>
        <p className={`${taskUi.taskCancelWarning} ${assignee ? 'text-[13px] leading-normal' : ''}`}>
          <img className="shrink-0" src={assignee ? assigneeAlertIcon : alertIcon} alt="" />
          {assignee ? (
            <span>
              {task.reviewedAt
                ? `완료를 취소하면 ${reviewer ? `${reviewer} 리더의 확인이` : '리더 확인도'} 자동 취소됩니다.`
                : '완료를 취소하면 업무가 진행 중으로 돌아갑니다.'}
              {(task.needsReview || task.reviewedAt) && (
                <>
                  <br />
                  다시 완료 제출 후 리더의 확인이 필요합니다.
                </>
              )}
            </span>
          ) : (
            '완료를 취소하면 리더 확인도 취소됩니다. 다시 완료 제출 후 리더 확인이 필요합니다.'
          )}
        </p>
        <div className={assignee ? 'grid gap-2' : taskUi.taskCompletion}>
          <label className={assignee ? 'text-[13px] font-bold' : undefined} htmlFor="task-cancel-reason">
            {assignee ? '취소 사유' : '취소 사유 (필수)'}
          </label>
          <Input.TextArea
            id="task-cancel-reason"
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            rows={3}
            maxLength={1000}
            showCount={!assignee}
            disabled={busy}
            aria-required="true"
            className={assignee ? `${taskUi.assigneeTextarea} h-22!` : undefined}
          />
        </div>
        <div className={taskUi.taskCancelHistory + (assignee ? ' [&>p]:gap-1! [&>p]:text-[13px]!' : '')}>
          <p>
            <img src={assignee ? assigneeHistoryIcon : historyIcon} alt="" />
            <strong className={assignee ? 'text-[13px]' : undefined}>
              기존 메모와 리더 확인 이력은 삭제되지 않습니다
            </strong>
          </p>
          <TaskHistory logs={task.logs} compact={assignee} />
          {assignee && (
            <p className="text-(--ds-danger)">
              취소 후 · 진행 중으로 변경 / {task.reviewedAt && '확인 자동 해제 / '}사유 저장
            </p>
          )}
        </div>
        {failed && <Alert type="error" title={failed} showIcon />}
      </div>
    </Modal>
  );
}
