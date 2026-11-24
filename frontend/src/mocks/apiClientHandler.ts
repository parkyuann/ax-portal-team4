import { bypass, http, HttpResponse } from 'msw';
import { activeRole, paths } from '../features/auth/authApi.ts';
import type { AuthContext } from '../features/auth/types.ts';
import type { ApiClient } from '../dev/AdminTokenList.tsx';

const endpoint = paths.api + '/admin/api-clients';
const rows: ApiClient[] = ['운영 현황 조회', '교육 일정 조회'].map((name, index) => ({
  id: String(index + 1), name, scope: 'READ', businessIds: ['1', '2'], createdBy: '1',
  createdAt: '2026-11-10T10:00:00+09:00', lastUsedAt: null, revokedAt: index ? '2026-11-12T10:00:00+09:00' : null,
}));
const tokenHashes = new Map<string, ApiClient>();
let nextId = rows.length + 1;

function errorResponse(status: number, code: string) {
  return HttpResponse.json({ error: { code } }, { status });
}

async function adminContext(request: Request): Promise<AuthContext | Response> {
  if (/^Bearer /i.test(request.headers.get('Authorization') ?? '')) return errorResponse(401, 'WRONG_AUTH_TYPE');
  const response = await fetch(bypass(new Request(new URL(paths.api + '/me', request.url), {
    credentials: 'same-origin',
    headers: request.headers.has('Cookie') ? { Cookie: request.headers.get('Cookie')! } : undefined,
  })));
  if (!response.ok) return errorResponse(response.status, response.status === 401 ? 'UNAUTHENTICATED' : 'FORBIDDEN');
  const context: AuthContext = await response.json();
  if (context.user.status !== 'ACTIVE' || activeRole(context)?.role !== 'ADMIN') return errorResponse(403, 'FORBIDDEN');
  if (request.method !== 'GET' && !request.headers.get('X-CSRF-Token')) return errorResponse(403, 'CSRF_INVALID');
  return context;
}

async function tokenHash(token: string) {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(token));
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
}

function queryInteger(value: string | null, defaultValue: number) {
  return value === null ? defaultValue : /^\d+$/.test(value) ? Number(value) : NaN;
}

export const apiClientHandlers = [
  http.get(endpoint, async ({ request }) => {
    const context = await adminContext(request);
    if (context instanceof Response) return context;
    const query = new URL(request.url).searchParams;
    const page = queryInteger(query.get('page'), 1);
    const size = queryInteger(query.get('size'), 20);
    if (!Number.isSafeInteger(page) || page < 1 || page > 2147483647 || !Number.isInteger(size) || size < 1 || size > 100) {
      return errorResponse(400, 'INVALID_QUERY');
    }
    return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
      totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
  }),
  http.post(endpoint, async ({ request }) => {
    const context = await adminContext(request);
    if (context instanceof Response) return context;
    const body = await request.json().catch(() => null) as Partial<Pick<ApiClient, 'name' | 'scope' | 'businessIds'>> | null;
    const validIds = new Set(context.availableBusinesses.map(business => business.id));
    if (!body || typeof body.name !== 'string' || !body.name.trim() || body.name.length > 200 || body.scope !== 'READ'
      || !Array.isArray(body.businessIds) || !body.businessIds.length || body.businessIds.some(id => !validIds.has(id))) {
      return errorResponse(422, 'VALIDATION_ERROR');
    }
    const token = 'axp_' + crypto.randomUUID().replaceAll('-', '');
    const hash = await tokenHash(token);
    const client: ApiClient = { id: String(nextId++), name: body.name.trim(), scope: 'READ',
      businessIds: [...new Set(body.businessIds)], createdBy: context.user.id,
      createdAt: new Date().toISOString(), lastUsedAt: null, revokedAt: null };
    rows.unshift(client);
    tokenHashes.set(hash, client);
    return HttpResponse.json({ client, token }, { status: 201, headers: { 'Cache-Control': 'no-store' } });
  }),
  http.delete(endpoint + '/:id', async ({ request, params }) => {
    const context = await adminContext(request);
    if (context instanceof Response) return context;
    const client = rows.find(row => row.id === params.id);
    if (!client) return errorResponse(404, 'NOT_FOUND');
    client.revokedAt ??= new Date().toISOString();
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(paths.api + '/integration/courses/:externalKey/summary', async ({ request, params }) => {
    const bearer = request.headers.get('Authorization')?.match(/^Bearer (axp_\S+)$/i);
    if (!bearer) return errorResponse(401, 'WRONG_AUTH_TYPE');
    const client = tokenHashes.get(await tokenHash(bearer[1]));
    if (!client) return errorResponse(401, 'UNAUTHENTICATED');
    if (client.revokedAt) return errorResponse(401, 'TOKEN_REVOKED');
    const businessId = new URL(request.url).searchParams.get('businessId');
    if (!businessId) return errorResponse(400, 'INVALID_QUERY');
    if (!client.businessIds.includes(businessId)) return errorResponse(403, 'FORBIDDEN');
    if (params.externalKey !== 'DEMO-COURSE') return errorResponse(404, 'NOT_FOUND');
    client.lastUsedAt = new Date().toISOString();
    return HttpResponse.json({ externalKey: params.externalKey, total: 3, done: 1, overdue: 0,
      dueSoon: 0, awaitingReview: 0, nextDue: null, lastActivityAt: '2026-11-10T01:00:00Z' });
  }),
];
