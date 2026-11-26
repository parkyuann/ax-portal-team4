import type { Task } from './types.ts';

export function isLeaderConfirmed(task: Pick<Task, 'status'>) {
  return task.status === '완료 · 리더 확인' || task.status === '완료 · 승인';
}

// 목업 표시 상태를 API의 DONE 의미로 묶는다. 리더 확인 여부와 완료 여부는 별개다.
export function isCompleted(task: Pick<Task, 'status'>) {
  return task.status === '승인 대기' || isLeaderConfirmed(task) || task.status === '완료';
}

export function taskStatusLabel(status: string) {
  if (status === '승인 대기') return '리더 확인 대기';
  if (status === '완료 · 승인') return '리더 확인 완료';
  return status;
}

export function isProgressStatus(status: string) {
  return status === '진행 중' || status === '승인 대기';
}
