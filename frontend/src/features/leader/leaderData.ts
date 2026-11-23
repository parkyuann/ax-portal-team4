import type { Task } from '../tasks/types.ts';
import { leaderApi, toTaskView } from './leaderApi.ts';
import type { CompletionLog, LeaderHomeData, Page, UserDto, ApprovalInput } from './leaderApi.ts';
import { leaderDocumentApi } from './leaderDocuments.ts';
import type { LeaderDocument, DocumentPreviewPage } from './leaderDocuments.ts';

export type ReviewTab = 'PENDING' | 'REVIEWED' | 'CANCEL' | 'ALL';
export interface ReviewRow { log: CompletionLog; task: Task; version: number }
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
  labels(signal: AbortSignal): Promise<{ organizations: { id: string; name: string }[]; areas: { id: string; name: string }[] }>;
  home(signal: AbortSignal, filters?: { orgUnitId?: string; areaId?: string }): Promise<LeaderHomeData>;
  courseTasks(courseId: string, page: number, signal: AbortSignal): Promise<Page<Task>>;
  reviews(tab: ReviewTab, page: number, signal: AbortSignal): Promise<Page<ReviewRow>>;
  detail(taskId: string, signal: AbortSignal): Promise<{ task: Task; version: number }>;
  review(taskId: string, version: number, key: string): Promise<void>;
  users(pending: boolean, query: string, page: number, signal: AbortSignal, filters?: { orgUnitId?: string; areaId?: string }): Promise<Page<UserDto>>;
  user(userId: string, signal: AbortSignal): Promise<UserDto>;
  approve(userId: string, body: ApprovalInput): Promise<void>;
  reject(userId: string, reason: string, version: number): Promise<void>;
  documents(query: string, page: number, signal: AbortSignal): Promise<Page<LeaderDocument>>;
  document(id: string, signal: AbortSignal): Promise<LeaderDocument>;
  documentFile(id: string, signal: AbortSignal): Promise<Blob>;
}
export function apiLeaderData(businessId: string, defaultScope?: { orgUnitId?: string; areaId?: string }): LeaderDataSource {
  return {
    documents: (query, page, signal) => leaderDocumentApi.list(businessId, query, page, signal),
    document: leaderDocumentApi.detail,
    documentFile: leaderDocumentApi.file,
    defaultScope,
    async labels(signal) { const [orgs, areas] = await Promise.all([leaderApi.lookups('org-units', businessId, signal), leaderApi.lookups('areas', businessId, signal)]); return { organizations: orgs.items, areas: areas.items }; },
    mode: 'api', home: (signal, filters = {}) => leaderApi.home({ businessId, ...filters }, signal),
    async courseTasks(id, page, signal) { const result = await leaderApi.courseTasks(id, page, signal); return { ...result, items: result.items.map(task => toTaskView({ task, logs: [] })) }; },
    async reviews(tab, page, signal) {
      const result = await leaderApi.logs({ businessId, page, size: 6,
        action: tab === 'ALL' ? undefined : tab === 'CANCEL' ? 'CANCEL' : 'COMPLETE', reviewState: tab === 'CANCEL' || tab === 'ALL' ? undefined : tab }, signal);
      const details = new Map(await Promise.all([...new Set(result.items.map(log => log.taskId))].map(async id => [id, await leaderApi.detail(id, signal)] as const)));
      return { ...result, items: result.items.map(log => ({ log, task: toTaskView(details.get(log.taskId)!), version: details.get(log.taskId)!.task.version })) };
    },
    async detail(id, signal) { const result = await leaderApi.detail(id, signal); return { task: toTaskView(result), version: result.task.version }; },
    async review(id, version, key) { await leaderApi.review(id, version, key); },
    users: (pending, q, page, signal, filters = {}) => leaderApi.users({ status: pending ? 'PENDING' : 'ACTIVE', q, page, size: 6, ...filters }, signal),
    user: leaderApi.user,
    async approve(id, body) { await leaderApi.approve(id, body); },
    async reject(id, reason, version) { await leaderApi.reject(id, reason, version); },
  };
}
