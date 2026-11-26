import { taskUi } from './taskUi.ts';
import { deadlineAdjustment, deadlineNotice as taskDeadlineNotice } from './taskOverview.ts';
import { formatTaskDate, formatTaskTimestamp } from './taskDates.ts';
import { isCompleted, isProgressStatus, taskStatusLabel } from './taskStatus.ts';
import type { Task, TaskMutation } from './types.ts';
import { useRef, useState } from 'react';
import { Alert, Button, Checkbox, Input, Modal } from 'antd';
import { StatusTag } from '../../shared/design-system/index.ts';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import { TaskCancelDialog } from './TaskCancelDialog.tsx';
import { TaskHistory } from './TaskHistory.tsx';
import infoIcon from './assets/task-detail-info.svg';
import closeIcon from './assets/task-detail-close.svg';
import assigneeInfoIcon from './assets/task-assignee-info.svg';
import checkedIcon from './assets/task-assignee-checked.svg';
import { AssigneeTaskModalTitle } from './AssigneeTaskModalTitle.tsx';

function scheduleChangeLabel(task: Task & { scheduleChange: NonNullable<Task['scheduleChange']> }) {
  const { previousDueDate, latestDeadline } = task.scheduleChange;
  if (task.dueDate !== latestDeadline.dueDate) {
    return `과정 일정이 변경됐습니다. 완료 당시 마감(${formatTaskDate(task.dueDate)})은 유지되며, 완료를 취소하면 새 마감(${formatTaskDate(latestDeadline.dueDate)})이 적용됩니다.`;
  }
  return `과정 일정 변경으로 마감이 ${formatTaskDate(previousDueDate)}에서 ${formatTaskDate(latestDeadline.dueDate)}로 변경됐습니다.`;
}

export function TaskDetailDialog({
  task,
  onClose,
  onComplete,
  onCancelComplete,
  focusCompletion,
  assignee = false,
}: {
  task?: Task | null;
  onClose: () => void;
  onComplete?: TaskMutation;
  onCancelComplete?: TaskMutation;
  focusCompletion?: boolean;
  assignee?: boolean;
}) {
  const { getContainer } = useDesignSystem();
  const [cancelling, setCancelling] = useState(false);
  const [checked, setChecked] = useState(false);
  const [memo, setMemo] = useState('');
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState<string>();
  const completion = useRef<HTMLElement>(null);
  const running = useRef(false);
  const canComplete = task && onComplete && task.permissions?.canComplete !== false && !isCompleted(task);
  function close() {
    if (running.current) return;
    setChecked(false);
    setMemo('');
    setFailed(undefined);
    onClose();
  }
  async function submit() {
    if (!checked || !canComplete || running.current || memo.length > 1000) return;
    running.current = true;
    setBusy(true);
    setFailed(undefined);
    try {
      await onComplete(task, memo);
      running.current = false;
      close();
    } catch (err) {
      setFailed(err instanceof Error ? err.message : '제출하지 못했습니다. 다시 시도해 주세요.');
    } finally {
      running.current = false;
      setBusy(false);
    }
  }
  if (cancelling && task && onCancelComplete)
    return (
      <TaskCancelDialog
        assignee={assignee}
        task={task}
        onConfirm={onCancelComplete}
        onClose={(done) => {
          setCancelling(false);
          if (done) close();
        }}
      />
    );
  const title = focusCompletion ? '완료 제출' : '할 일 상세';
  const adjustment = task && deadlineAdjustment(task);
  const deadlineNotice = task && taskDeadlineNotice(task);
  const latest = task?.logs?.at(-1);
  const showSubmitted = assignee && Boolean(task && isCompleted(task));
  const showCompletion = Boolean(canComplete || (assignee && task));
  const readOnlyCompletion = !canComplete;
  const completionChecked = showSubmitted || Boolean(canComplete && checked);
  const visibleMemo = showSubmitted ? (task?.logs?.findLast((log) => log.action === 'COMPLETE')?.memo ?? '') : memo;
  const dueDate = task?.dueDate;
  const date = dueDate && formatTaskDate(dueDate);
  const footer = (
    <>
      <Button onClick={close} disabled={busy}>
        {assignee && canComplete ? '취소' : '닫기'}
      </Button>
      {onCancelComplete && task && task.permissions?.canCancel !== false && isCompleted(task) && (
        <Button danger onClick={() => setCancelling(true)}>
          완료 취소
        </Button>
      )}
      {(canComplete || (assignee && task && !showSubmitted)) && (
        <Button
          type="primary"
          className={assignee ? 'min-w-30.25 bg-(--ds-brand)! border-(--ds-brand)! disabled:opacity-50' : undefined}
          onClick={submit}
          loading={busy}
          disabled={!canComplete || !checked}
        >
          완료 및 메모 제출
        </Button>
      )}
    </>
  );
  return (
    <Modal
      open={Boolean(task)}
      title={assignee ? <AssigneeTaskModalTitle title={title} onBack={close} busy={busy} /> : title}
      onCancel={close}
      afterOpenChange={(open) => {
        if (open && focusCompletion) completion.current?.focus();
      }}
      width={640}
      closable={!assignee && !busy}
      mask={{ closable: !busy }}
      keyboard={!busy}
      centered
      getContainer={getContainer}
      className={assignee ? taskUi.assigneeDialog : taskUi.taskDetailDialog}
      closeIcon={<img src={closeIcon} alt="" />}
      footer={assignee ? <div className={taskUi.assigneeFooter}>{footer}</div> : footer}
    >
      {task && (
        <div className={taskUi.taskDetailContent}>
          <p className={assignee ? 'text-[13px] text-(--ds-secondary)' : taskUi.taskDetailMuted}>
            {task.course} / {task.area}
          </p>
          <div className={taskUi.taskDetailStatus}>
            <StatusTag
              lightProgress={isProgressStatus(task.status)}
              todayDeadline={task.status === '오늘 마감'}
              tone={task.tone ?? (task.overdue ? 'danger' : 'warning')}
            >
              {taskStatusLabel(task.status)}
            </StatusTag>
            {assignee && <span className="break-all text-(--ds-secondary)">업무 번호&nbsp; {task.id}</span>}
          </div>
          <div
            className={
              assignee
                ? 'grid gap-3 [&_h3]:font-(family-name:--ds-font-body)! [&_h3]:text-[22px] [&_h3]:leading-normal [&_h3]:font-bold'
                : taskUi.taskDetailHeading
            }
          >
            <h3>{task.title}</h3>
            {task.description && <p className={`${taskUi.taskDetailMuted} whitespace-pre-wrap`}>{task.description}</p>}
          </div>
          <dl
            className={
              taskUi.taskDetailFields +
              (assignee ? ' [&_dt]:text-[13px]! [&_dd]:flex [&_dd]:items-center [&_dd]:py-2!' : '')
            }
          >
            <div>
              <dt>담당자</dt>
              <dd>
                {task.assigneeName ?? task.delegate ?? '담당자 정보 없음'}
                {task.delegate && ' · 대리 업무'}
              </dd>
            </div>
            <div>
              <dt>마감일</dt>
              <dd>
                {dueDate ? (
                  <time dateTime={dueDate}>
                    {assignee && date !== '마감 없음'
                      ? `${dueDate.slice(0, 4)}. ${date!.replace('.', '. ').replace('(', '. (')}`
                      : date}
                  </time>
                ) : (
                  '마감 없음'
                )}
              </dd>
            </div>
          </dl>
          {assignee ? (
            <p
              className={
                taskUi.taskDetailNotice +
                ' text-[13px]!' +
                (deadlineNotice ? '' : ' bg-(--ds-subtle)! text-(--ds-secondary)')
              }
            >
              <img
                className={deadlineNotice ? 'shrink-0' : 'shrink-0 grayscale opacity-60'}
                src={assigneeInfoIcon}
                alt=""
              />
              <span>{deadlineNotice || (dueDate ? '마감 변경 없음' : '마감일이 없는 업무입니다.')}</span>
            </p>
          ) : (
            adjustment && (
              <p className={taskUi.taskDetailNotice}>
                <img src={infoIcon} alt="" />
                {adjustment}
              </p>
            )
          )}
          {task.scheduleChange && (
            <p className={taskUi.taskDetailNotice}>
              <img src={infoIcon} alt="" />
              {scheduleChangeLabel({ ...task, scheduleChange: task.scheduleChange })}
            </p>
          )}
          {!assignee && (
            <details className={taskUi.taskDetailDeadline} aria-label="마감 계산 근거">
              <summary className="cursor-pointer text-sm font-semibold">마감 계산 근거</summary>
              {task.dueDate ? (
                <dl className={taskUi.taskDetailFields}>
                  <div>
                    <dt>기준일</dt>
                    <dd>{formatTaskDate(task.baseDate, '정보 없음')}</dd>
                  </div>
                  <div>
                    <dt>기한 계산</dt>
                    <dd>
                      {typeof task.offset === 'number' && Number.isInteger(task.offset)
                        ? task.offset === 0
                          ? '기준일 당일'
                          : `기준일로부터 ${Math.abs(task.offset)}일 ${task.offset > 0 ? '후' : '전'}`
                        : '정보 없음'}
                    </dd>
                  </div>
                  <div>
                    <dt>원래 기한</dt>
                    <dd>{formatTaskDate(task.rawDate, '정보 없음')}</dd>
                  </div>
                  <div>
                    <dt>영업일 마감</dt>
                    <dd>{task.dueDate ? formatTaskDate(task.dueDate) : '마감 없음'}</dd>
                  </div>
                </dl>
              ) : (
                <p className={taskUi.taskDetailMuted}>마감일이 없는 업무입니다.</p>
              )}
            </details>
          )}
          {showCompletion && (
            <section
              ref={completion}
              tabIndex={-1}
              className={assignee ? 'grid gap-6' : taskUi.taskCompletion}
              aria-label={showSubmitted ? '완료 제출 내역' : '완료 제출'}
            >
              <div className="flex flex-wrap items-center gap-2">
                <Checkbox
                  checked={completionChecked}
                  disabled={busy || readOnlyCompletion}
                  onChange={(event) => setChecked(event.target.checked)}
                  className={
                    assignee
                      ? 'relative font-bold [&_.ant-checkbox-inner]:size-5 [&_.ant-checkbox-inner]:rounded [&>span:last-child]:ps-1! [&>span:last-child]:pe-0!' +
                        (completionChecked ? ' [&_.ant-checkbox-inner]:opacity-0!' : '') +
                        (showSubmitted ? ' text-(--ds-text)!' : '')
                      : undefined
                  }
                >
                  {assignee && completionChecked && (
                    <img
                      className="pointer-events-none absolute top-1/2 left-0 -translate-y-1/2"
                      src={checkedIcon}
                      alt=""
                    />
                  )}
                  업무를 완료했습니다
                </Checkbox>
                {assignee && task.needsReview && (
                  <span className="rounded bg-(--ds-subtle) px-2 py-0.75 text-xs leading-normal font-bold text-(--ds-secondary)">
                    {task.reviewedAt ? '리더 확인 완료' : showSubmitted ? '리더 확인 대기' : '리더 확인 필요'}
                  </span>
                )}
              </div>
              <div className="grid gap-2">
                <label className={assignee ? 'text-[13px] font-bold' : undefined} htmlFor="task-completion-memo">
                  제출 메모
                </label>
                <Input.TextArea
                  id="task-completion-memo"
                  value={visibleMemo}
                  onChange={(event) => setMemo(event.target.value)}
                  readOnly={readOnlyCompletion}
                  placeholder={showSubmitted ? '제출한 메모가 없습니다.' : undefined}
                  disabled={busy}
                  maxLength={1000}
                  showCount={!assignee}
                  rows={4}
                  className={assignee ? `${taskUi.assigneeTextarea} h-28!` : undefined}
                />
              </div>
              <div className="flex flex-wrap justify-between gap-2 text-(--ds-secondary)">
                <p className={assignee ? 'text-xs' : taskUi.taskDetailMuted}>
                  {assignee && readOnlyCompletion && !showSubmitted
                    ? '현재 이 업무는 완료 제출할 수 없습니다.'
                    : '제출 메모는 리더의 활동 피드에 공유됩니다.'}
                </p>
                {assignee && <span className="text-xs">{visibleMemo.length.toLocaleString('ko-KR')} / 1,000</span>}
              </div>
            </section>
          )}
          {failed && <Alert type="error" title={failed} showIcon />}
          {assignee ? (
            latest ? (
              <details className="text-xs text-(--ds-secondary)">
                <summary className="cursor-pointer list-none">
                  최근 이력 · {formatTaskTimestamp(latest.createdAt)} {latest.actor?.name}
                </summary>
                <div className="mt-3">
                  <TaskHistory logs={task.logs} />
                </div>
              </details>
            ) : (
              <p className="text-xs text-(--ds-secondary)">최근 이력 · 처리 이력이 없습니다.</p>
            )
          ) : (
            <TaskHistory logs={task.logs} />
          )}
        </div>
      )}
    </Modal>
  );
}
