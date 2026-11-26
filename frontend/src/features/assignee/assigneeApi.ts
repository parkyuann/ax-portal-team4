import { presentTask } from '../tasks/taskOverview.ts';
import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';
import { toTaskView, type TaskDetail, type TaskDto, taskApi } from '../tasks/taskApi.ts';

export interface AssigneeCourse {
  id: string;
  name: string;
  startDate: string;
  endDate: string;
}
export interface AssigneeHomeSummary {
  counts: { overdue: number; dueSoon: number; dueWithin7Days: number; noDue: number };
  courses: { id: string; name: string; total: number; done: number; overdue: number }[];
}
export interface AssigneeTaskQuery {
  page: number;
  size: number;
  status?: TaskDto['status'];
  deadlineState?: TaskDto['deadlineState'];
  courseId?: string;
  q?: string;
  from?: string;
  to?: string;
}

function taskPage(businessId: string, query: AssigneeTaskQuery, signal: AbortSignal) {
  return request<Page<TaskDto>>('/tasks/my?' + queryString({ businessId, ...query }), { signal });
}

async function allPages<T>(path: string, query: Record<string, string>, signal: AbortSignal) {
  const items: T[] = [];
  for (let page = 1; ; page += 1) {
    const result = await request<Page<T>>(path + '?' + queryString({ ...query, page, size: 100 }), { signal });
    items.push(...result.items);
    if (page >= result.totalPages) return items;
  }
}

export const assigneeApi = {
  taskPage,
  homeSummary: (businessId: string, signal: AbortSignal) =>
    request<AssigneeHomeSummary>('/home/assignee?' + queryString({ businessId }), { signal }),
  async taskCounts(businessId: string, today: string, signal: AbortSignal) {
    const first = { page: 1, size: 1 };
    const [all, done, late, due] = await Promise.all([
      taskPage(businessId, first, signal),
      taskPage(businessId, { ...first, status: 'DONE' }, signal),
      taskPage(businessId, { ...first, status: 'TODO', deadlineState: 'OVERDUE' }, signal),
      taskPage(businessId, { ...first, status: 'TODO', from: today, to: today }, signal),
    ]);
    return {
      total: all.totalElements,
      completed: done.totalElements,
      overdue: late.totalElements,
      dueToday: due.totalElements,
    };
  },
  tasks: (businessId: string, signal: AbortSignal) => allPages<TaskDto>('/tasks/my', { businessId }, signal),
  todayTasks: (businessId: string, today: string, signal: AbortSignal) =>
    allPages<TaskDto>('/tasks/my', { businessId, status: 'TODO', from: today, to: today }, signal),
  courses: (businessId: string, signal: AbortSignal) => allPages<AssigneeCourse>('/courses', { businessId }, signal),
  course: (id: string, signal: AbortSignal) =>
    request<AssigneeCourse>('/courses/' + encodeURIComponent(id), { signal }),
  courseTasks: taskApi.courseTasks,
  detail: taskApi.detail,
  change: (task: TaskDto, action: 'complete' | 'cancel', memo: string) =>
    request<TaskDto>('/tasks/' + encodeURIComponent(task.id) + '/' + action, {
      method: 'POST',
      body: { version: task.version, memo: memo.trim() },
      idempotencyKey: crypto.randomUUID(),
    }),
};

export function assigneeTaskView(
  detail: TaskDetail,
  today: string,
  areas: ReadonlyMap<string, string>,
  user?: { id: string; name: string },
) {
  // 담당자는 USR02를 쓸 수 없어, 배정 목록 중 로그인 사용자 본인만 이름으로 표시한다.
  const view = toTaskView(detail, user && new Map([[user.id, user.name]]));
  const confirmed = detail.task.status === 'DONE' && detail.task.reviewedAt;
  return presentTask(
    {
      ...view,
      courseId: detail.task.courseId,
      area: areas.get(view.area) ?? view.area,
      status: confirmed ? '완료 · 리더 확인' : view.status,
      tone: detail.task.status === 'DONE' ? (confirmed || !detail.task.needsReview ? 'success' : 'warning') : undefined,
    },
    today,
  );
}
