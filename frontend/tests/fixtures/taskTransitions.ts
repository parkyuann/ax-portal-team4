import type { Task, TaskAction, TaskEvent, TaskLog } from '../../src/features/tasks/types.ts';
import { isCompleted } from '../../src/features/tasks/taskStatus.ts';
export { isCompleted } from '../../src/features/tasks/taskStatus.ts';
export const cancellationMemoLimit = 1000;

// 개발 목업 전용. 실제 권한·버전·일정 재계산은 서버가 검증한다.
export function transitionTask(task: Task, action: TaskAction, memo: string | null, event: TaskEvent): Task {
  if (action === 'REVIEW') {
    if (task.status !== '승인 대기' || task.needsReview === false || task.permissions?.canReview === false) {
      throw new Error('이 업무는 승인할 수 없습니다.');
    }
    const logs = [...(task.logs ?? [])];
    const index = logs.findIndex((log) => log.action === 'COMPLETE');
    if (index === -1) throw new Error('완료 제출 기록을 찾을 수 없습니다.');
    const submission = logs[index];
    logs[index] = { ...submission, reviewedAt: event.createdAt };
    const review: TaskLog = {
      ...event,
      action,
      memo: null,
      rawDate: submission.rawDate,
      dueDate: submission.dueDate,
      reviewedAt: null,
    };
    return { ...task, status: '완료 · 승인', tone: 'success', reviewedAt: event.createdAt, logs: [review, ...logs] };
  }
  if (action !== 'COMPLETE' && action !== 'CANCEL') throw new Error('지원하지 않는 처리입니다.');
  if (task.permissions?.[action === 'COMPLETE' ? 'canComplete' : 'canCancel'] === false) {
    throw new Error('이 업무를 처리할 권한이 없습니다.');
  }
  if ((action === 'CANCEL') !== isCompleted(task)) throw new Error('이미 처리 상태가 변경되었습니다.');
  if (action === 'COMPLETE' && (memo?.length ?? 0) > 1000) throw new Error('제출 메모는 1,000자 이내로 입력하세요.');
  if (action === 'CANCEL' && (!(memo ?? '').trim() || (memo?.length ?? 0) > cancellationMemoLimit))
    throw new Error('취소 사유를 1~1,000자로 입력하세요.');
  const logs = [...(task.logs ?? [])];
  if (action === 'CANCEL') {
    const completionIndex = logs.findIndex((log) => log.action === 'COMPLETE');
    if (completionIndex !== -1) logs[completionIndex] = { ...logs[completionIndex], reviewedAt: null };
  }
  const log: TaskLog = {
    ...event,
    action,
    memo: action === 'CANCEL' ? (memo ?? '').trim() : memo,
    rawDate: task.rawDate ?? null,
    dueDate: task.dueDate ?? null,
    reviewedAt: null,
  };
  return {
    ...task,
    ...(action === 'CANCEL' ? task.scheduleChange?.latestDeadline : undefined),
    resumeStatus: action === 'COMPLETE' ? task.status : task.resumeStatus,
    resumeTone: action === 'COMPLETE' ? task.tone : task.resumeTone,
    status:
      action === 'COMPLETE' ? (task.needsReview === false ? '완료' : '승인 대기') : (task.resumeStatus ?? '진행 중'),
    tone: action === 'COMPLETE' ? (task.needsReview === false ? 'success' : 'warning') : (task.resumeTone ?? 'info'),
    reviewedAt: null,
    logs: [log, ...logs],
  };
}
