import { http, HttpResponse } from 'msw';
import { auditEndpoint } from '../dev/auditApi.ts';
import type { AuditLog } from '../dev/auditApi.ts';
import { auditExamples } from '../dev/auditLogs.ts';
import { kstDate } from '../dev/complianceReport.ts';

export function auditLogHandler(endpoint = auditEndpoint) {
  return http.get(endpoint, ({ request }) => {
    const query = new URL(request.url).searchParams;
    const page = Number(query.get('page') ?? 1);
    const size = Number(query.get('size') ?? 20);
    const from = query.get('from');
    const to = query.get('to');
    if (!Number.isInteger(page) || page < 1 || !Number.isInteger(size) || size < 1 || size > 100 || (from && to && from > to)) {
      return HttpResponse.json({ error: { code: 'VALIDATION_ERROR', message: '조회 범위를 확인해 주세요.' } }, { status: 422 });
    }
    const businessId = query.get('businessId');
    const fixtures: AuditLog[] = businessId === 'business-2' ? [] : auditExamples('business-1').map(row => ({
      id: row.id, businessId: businessId ?? row.businessId, action: row.action, targetType: row.targetType,
      targetId: row.targetId, actorId: row.actorId ?? 'example-system', createdAt: row.createdAt, changes: row.changes,
    }));
    const rows = fixtures.filter(row => {
      const date = kstDate(new Date(row.createdAt));
      return (!query.has('action') || row.action === query.get('action'))
        && (!query.has('targetId') || row.targetId === query.get('targetId'))
        && (!query.has('targetType') || row.targetType === query.get('targetType'))
        && (!from || date >= from) && (!to || date <= to);
    });
    return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
      totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
  });
}
