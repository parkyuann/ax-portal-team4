import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';
import type { Task, TaskLog } from './types.ts';
import { shiftReasonLabel } from './shiftReasons.ts';

export interface CompletionLog extends TaskLog {
  taskId: string;
  courseId: string;
  taskTitle: string;
}
export interface TaskDto {
  id: string;
  businessId: string;
  courseId: string;
  courseName: string;
  templateId: string;
  templateName: string;
  title: string;
  areaId: string;
  assigneeIds: string[];
  cycleNo: number;
  cycleStart: string | null;
  cycleEnd: string | null;
  baseDate: string | null;
  offset: number;
  rawDate: string | null;
  dueDate: string | null;
  shiftReasons: string[];
  status: 'TODO' | 'DONE';
  deadlineState: 'OVERDUE' | 'DUE_SOON' | 'WITHIN_7_DAYS' | 'NORMAL' | 'NO_DUE';
  needsReview: boolean;
  completedBy: string | null;
  completedAt: string | null;
  reviewedBy: string | null;
  reviewedAt: string | null;
  documentId: string | null;
  version: number;
  updatedAt: string;
  permissions: Required<NonNullable<Task['permissions']>>;
}
export interface TaskDetail {
  task: TaskDto;
  logs: CompletionLog[];
}

const id = encodeURIComponent;
export const taskApi = {
  logs: (
    query: {
      businessId: string;
      courseId?: string;
      action?: 'COMPLETE' | 'CANCEL' | 'REVIEW';
      reviewState?: 'PENDING' | 'REVIEWED';
      from?: string;
      to?: string;
      page?: number;
      size?: number;
    },
    signal?: AbortSignal,
  ) => request<Page<CompletionLog>>('/completion-logs?' + queryString(query), { signal }),
  detail: (taskId: string, signal?: AbortSignal) => request<TaskDetail>(`/tasks/${id(taskId)}`, { signal }),
  courseTasks: (courseId: string, page: number, signal?: AbortSignal) =>
    request<Page<TaskDto>>(`/courses/${id(courseId)}/tasks?` + queryString({ page, size: 6 }), { signal }),
  review: (taskId: string, version: number, idempotencyKey: string) =>
    request<TaskDto>(`/tasks/${id(taskId)}/review`, { method: 'POST', body: { version }, idempotencyKey }),
  cancel: (taskId: string, version: number, memo: string, idempotencyKey: string) =>
    request<TaskDto>(`/tasks/${id(taskId)}/cancel`, { method: 'POST', body: { version, memo }, idempotencyKey }),
};

/** 서버 Task에는 담당자 이름이 없고 assigneeIds만 있어, 화면이 알고 있는 이름으로 담당자 칸 문구를 만든다. */
export function assigneeLabel(ids: readonly string[] | undefined, names: ReadonlyMap<string, string>) {
  if (!ids?.length) return '미배정';
  const known = ids.flatMap((id) => names.get(id) || []);
  if (!known.length) return undefined;
  const unknown = ids.length - known.length;
  return known.join(' · ') + (unknown ? ` 외 ${unknown}명` : '');
}
export function toTaskView({ task, logs }: TaskDetail, names?: ReadonlyMap<string, string>): Task {
  return {
    id: task.id,
    title: task.title,
    course: task.courseName,
    area: task.areaId,
    dueDate: task.dueDate,
    ...(names && { assigneeName: assigneeLabel(task.assigneeIds, names) }),
    baseDate: task.baseDate,
    rawDate: task.rawDate,
    offset: task.offset,
    shiftReason: shiftReasonLabel(task.shiftReasons),
    status:
      task.status === 'DONE'
        ? task.needsReview && !task.reviewedAt
          ? '승인 대기'
          : '완료'
        : task.deadlineState === 'OVERDUE'
          ? '마감 지남'
          : '미완료',
    needsReview: task.needsReview,
    reviewedAt: task.reviewedAt,
    permissions: task.permissions,
    logs,
    documentId: task.documentId,
    overdue: task.deadlineState === 'OVERDUE',
  };
}
