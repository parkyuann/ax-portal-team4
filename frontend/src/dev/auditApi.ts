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
  actorId: string | null;
  createdAt: string;
  changes: { field: string; before: unknown; after: unknown }[];
}

export function listAuditLogs(query: { businessId?: string; page: number; size?: number; action?: string; from?: string; to?: string }, signal: AbortSignal) {
  return request<Page<AuditLog>>(auditPath + '?' + queryString({ size: auditPageSize, ...query }), { signal });
}

const changeLabels: Record<string, string> = {
  startDate: '시작일',
  endDate: '종료일',
  length: '과정 유형',
  recalculated: '마감 재계산 건수',
  preservedCompleted: '완료 유지 건수',
};

function displayValue(field: string, value: unknown) {
  if (value == null) return '—';
  if (field === 'length' && value === 'SHORT') return '단기';
  if (field === 'length' && value === 'LONG') return '장기';
  return typeof value === 'string' ? value : JSON.stringify(value);
}

function displayActive(value: unknown) {
  if (value === true || value === 'true') return '활성';
  if (value === false || value === 'false') return '비활성';
  return displayValue('active', value);
}

export function auditLogToRow(log: AuditLog): AuditRow {
  return {
    ...log,
    businessId: log.businessId ?? '',
    org: '조직 정보 없음',
    source: '감사 로그 API',
    reason: '사유 필드 없음',
    changes: log.changes.map(({ field, before, after }) => {
      if (log.action === 'QA_UPDATE' && field === 'active') {
        return {
          field: '활성 상태',
          before: displayActive(before),
          after: displayActive(after),
          valuesUnrecorded: before == null && after == null,
        };
      }
      return {
        field: Object.hasOwn(changeLabels, field) ? changeLabels[field] : field,
        before: displayValue(field, before),
        after: displayValue(field, after),
      };
    }),
  };
}
