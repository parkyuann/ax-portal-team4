import { paths, request } from '../features/auth/authApi.ts';
import { queryString } from '../features/leader/leaderApi.ts';
import type { Page } from '../features/leader/leaderApi.ts';
import type { AuditRow } from './auditLogs.ts';

export const auditPath = '/admin/audit-logs';
export const auditEndpoint = paths.api + auditPath;
export const auditPageSize = 7;

export interface AuditLog {
  id: string;
  businessId: string | null;
  action: string;
  targetType: string;
  targetId: string;
  actorId: string;
  createdAt: string;
  changes: { field: string; before: unknown; after: unknown }[];
}

export function listAuditLogs(query: { businessId?: string; page: number; size?: number; action?: string; from?: string; to?: string }, signal: AbortSignal) {
  return request<Page<AuditLog>>(auditPath + '?' + queryString({ size: auditPageSize, ...query }), { signal });
}

function displayValue(value: unknown) {
  if (value == null) return '—';
  return typeof value === 'string' ? value : JSON.stringify(value);
}

export function auditLogToRow(log: AuditLog): AuditRow {
  return {
    ...log,
    businessId: log.businessId ?? '',
    org: '조직 정보 없음',
    source: '감사 로그 API',
    reason: '사유 필드 없음',
    changes: log.changes.map(change => ({ field: change.field, before: displayValue(change.before), after: displayValue(change.after) })),
  };
}
