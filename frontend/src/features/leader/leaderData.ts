import type { Task } from '../tasks/types.ts';
import { leaderApi, type LeaderHomeData } from './leaderApi.ts';
import { type LeaderDocument, type DocumentPreviewPage } from '../documents/documentApi.ts';
import { toTaskView, type CompletionLog, type TaskDto, taskApi } from '../tasks/taskApi.ts';
import { type Page } from '../../shared/api/page.ts';
import { type UserDto, type ApprovalInput, userApi } from '../users/userApi.ts';
import { lookupApi } from '../../shared/api/lookupApi.ts';
import { documentApi } from '../documents/documentApi.ts';

export type ReviewTab = 'PENDING' | 'REVIEWED' | 'CANCEL' | 'ALL';
export interface ReviewRow {
  log: CompletionLog;
  task: Task;
  version: number;
}
export function completionLogQuery(businessId: string, tab: ReviewTab, page: number, size: number, courseId?: string) {
  return {
    businessId,
    page,
    size,
    courseId,
    action: tab === 'ALL' ? undefined : tab === 'CANCEL' ? ('CANCEL' as const) : ('COMPLETE' as const),
    reviewState: tab === 'CANCEL' || tab === 'ALL' ? undefined : tab,
  };
}
export interface LeaderDataSource {
  mode: 'api' | 'mock';
  defaultScope?: { orgUnitId?: string; areaId?: string };
  presentation?: {
    workStatus?: string;
    announcement?: { title: string; publisher: string; period: string; body: string };
    notifications?: { id: string; title: string }[];
    applicationDates?: Record<string, string>;
    approvalStats?: { approvedToday: number; rejectedToday: number };
    documents?: Record<string, { description: string; icon: number; pages: DocumentPreviewPage[] }>;
  };
  labels(
    signal: AbortSignal,
  ): Promise<{ organizations: { id: string; name: string }[]; areas: { id: string; name: string }[] }>;
  home(signal: AbortSignal, filters?: { orgUnitId?: string; areaId?: string }): Promise<LeaderHomeData>;
  courseTasks(courseId: string, page: number, signal: AbortSignal): Promise<Page<Task>>;
  reviews(tab: ReviewTab, page: number, signal: AbortSignal, courseId?: string): Promise<Page<ReviewRow>>;
  reviewCounts?(signal: AbortSignal): Promise<Partial<Record<ReviewTab, number>>>;
  detail(taskId: string, signal: AbortSignal): Promise<{ task: Task; version: number }>;
  review(taskId: string, version: number, key: string): Promise<void>;
  cancel?(taskId: string, version: number, memo: string, key: string): Promise<unknown>;
  users(
    pending: boolean,
    query: string,
    page: number,
    signal: AbortSignal,
    filters?: { orgUnitId?: string; areaId?: string },
  ): Promise<Page<UserDto>>;
  user(userId: string, signal: AbortSignal): Promise<UserDto>;
  approve(userId: string, body: ApprovalInput): Promise<void>;
  reject(userId: string, reason: string, version: number): Promise<void>;
  documents(query: string, page: number, signal: AbortSignal): Promise<Page<LeaderDocument>>;
  document(id: string, signal: AbortSignal): Promise<LeaderDocument>;
  documentFile(id: string, signal: AbortSignal): Promise<Blob>;
}
export function apiLeaderData(
  businessId: string,
  defaultScope?: { orgUnitId?: string; areaId?: string },
): LeaderDataSource {
  // 담당자 이름은 USR02로 사람마다 한 번만 조회한다. 조회하지 못한 사람은 캐시하지 않고 '외 N명'으로 표시한다.
  const userNames = new Map<string, string>();
  async function assigneeNames(tasks: readonly TaskDto[], signal: AbortSignal) {
    const missing = [...new Set(tasks.flatMap((task) => task.assigneeIds ?? []))].filter((id) => !userNames.has(id));
    await Promise.all(
      missing.map((id) =>
        userApi.user(id, signal).then(
          (user) => {
            if (user.name) userNames.set(id, user.name);
          },
          () => undefined,
        ),
      ),
    );
    return userNames;
  }
  return {
    documents: (query, page, signal) => documentApi.list(businessId, query, page, signal),
    document: documentApi.detail,
    documentFile: documentApi.file,
    defaultScope,
    async labels(signal) {
      const [orgs, areas] = await Promise.all([
        lookupApi.list('org-units', businessId, signal),
        lookupApi.list('areas', businessId, signal),
      ]);
      return { organizations: orgs.items, areas: areas.items };
    },
    mode: 'api',
    home: (signal, filters = {}) => leaderApi.home({ businessId, ...filters }, signal),
    async courseTasks(id, page, signal) {
      const result = await taskApi.courseTasks(id, page, signal);
      const names = await assigneeNames(result.items, signal);
      return { ...result, items: result.items.map((task) => toTaskView({ task, logs: [] }, names)) };
    },
    async reviews(tab, page, signal, courseId) {
      const result = await taskApi.logs(completionLogQuery(businessId, tab, page, 6, courseId), signal);
      const details = new Map(
        await Promise.all(
          [...new Set(result.items.map((log) => log.taskId))].map(
            async (id) => [id, await taskApi.detail(id, signal)] as const,
          ),
        ),
      );
      const names = await assigneeNames(
        [...details.values()].map((detail) => detail.task),
        signal,
      );
      return {
        ...result,
        items: result.items.map((log) => ({
          log,
          task: toTaskView(details.get(log.taskId)!, names),
          version: details.get(log.taskId)!.task.version,
        })),
      };
    },
    async reviewCounts(signal) {
      return Object.fromEntries(
        await Promise.all(
          (['PENDING', 'REVIEWED', 'CANCEL'] as const).map(async (tab) => {
            const result = await taskApi.logs(completionLogQuery(businessId, tab, 1, 1), signal);
            return [tab, result.totalElements] as const;
          }),
        ),
      );
    },
    async detail(id, signal) {
      const result = await taskApi.detail(id, signal);
      return { task: toTaskView(result, await assigneeNames([result.task], signal)), version: result.task.version };
    },
    async review(id, version, key) {
      await taskApi.review(id, version, key);
    },
    cancel: taskApi.cancel,
    users: (pending, q, page, signal, filters = {}) =>
      userApi.users({ status: pending ? 'PENDING' : 'ACTIVE', q, page, size: 6, ...filters }, signal),
    user: userApi.user,
    async approve(id, body) {
      await userApi.approve(id, body);
    },
    async reject(id, reason, version) {
      await userApi.reject(id, reason, version);
    },
  };
}
