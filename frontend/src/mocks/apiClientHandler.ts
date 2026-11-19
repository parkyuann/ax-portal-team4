import { http, HttpResponse } from 'msw';
import { paths } from '../features/auth/authApi.ts';
import { apiClientsPath } from '../dev/AdminTokenList.tsx';
import type { ApiClient } from '../dev/AdminTokenList.tsx';

export const apiClientHandler = http.get(paths.api + apiClientsPath, ({ request }) => {
  const query = new URL(request.url).searchParams;
  const page = Number(query.get('page') ?? 1);
  const size = Number(query.get('size') ?? 20);
  if (!Number.isInteger(page) || page < 1 || !Number.isInteger(size) || size < 1 || size > 100) {
    return HttpResponse.json({ error: { code: 'VALIDATION_ERROR' } }, { status: 422 });
  }
  const rows: ApiClient[] = ['운영 현황 조회', '교육 일정 조회'].map((name, index) => ({
    id: String(index + 1), name, scope: 'READ', businessIds: ['1', '2'], createdBy: '1',
    createdAt: '2026-11-10T10:00:00+09:00', lastUsedAt: null, revokedAt: index ? '2026-11-12T10:00:00+09:00' : null,
  }));
  return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
    totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
});
