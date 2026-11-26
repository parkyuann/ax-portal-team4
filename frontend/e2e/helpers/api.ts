import { expect, request, type APIRequestContext, type APIResponse } from '@playwright/test';
import { randomUUID } from 'node:crypto';

export const baseURL = (process.env.E2E_BASE_URL || 'http://localhost:3000').replace(/\/?$/, '/');

// 실행마다 바뀌는 접미사. 상태를 바꾸는 테스트는 이 접미사로 직접 만든 데이터만 다룬다.
export const runId = process.env.E2E_RUN_ID || new Date().toISOString().replace(/\D/g, '').slice(2, 14);

export type Session = {
  api: APIRequestContext;
  get: (path: string) => Promise<APIResponse>;
  send: (
    method: 'POST' | 'PATCH' | 'PUT' | 'DELETE',
    path: string,
    data?: unknown,
    options?: { idempotent?: boolean; multipart?: Record<string, unknown> },
  ) => Promise<APIResponse>;
  dispose: () => Promise<void>;
};

// 데모 로그인 후 CSRF 토큰을 붙여 요청하는 API 세션.
export async function login(account: { email: string; name: string }): Promise<Session> {
  const api = await request.newContext({ baseURL });
  const csrf = async () => (await (await api.get('api/auth/config')).json()).csrfToken as string;
  const response = await api.post('api/auth/login', { headers: { 'X-CSRF-Token': await csrf() }, data: account });
  expect(response.status(), `${account.email} 로그인`).toBe(200);
  const token = await csrf();
  return {
    api,
    get: (path) => api.get(path),
    send: (method, path, data, options = {}) =>
      api.fetch(path, {
        method,
        headers: { 'X-CSRF-Token': token, ...(options.idempotent ? { 'Idempotency-Key': randomUUID() } : {}) },
        ...(options.multipart ? { multipart: options.multipart as never } : { data: data ?? {} }),
      }),
    dispose: () => api.dispose(),
  };
}

export async function json<T = any>(response: APIResponse, status: number, label: string): Promise<T> {
  const body = await response.text();
  expect(response.status(), `${label}: ${body.slice(0, 300)}`).toBe(status);
  return (body ? JSON.parse(body) : undefined) as T;
}

// 시드 기준 ID (seed/dev-seed.sql, 사업 1). 문자열 ID 계약을 따른다.
export const seed = {
  business: { id: '1', name: '사업 1' },
  org: { org1: { id: '1', name: '조직 단위 1' }, org2: { id: '2', name: '조직 단위 2' } },
  area: { area1: { id: '1', code: 'area1' } },
  user: { user01: '6', new01: '20' },
};

export function addDays(date: string, days: number) {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

export const todayKst = () => new Date(Date.now() + 9 * 3600_000).toISOString().slice(0, 10);

// 관리자로 사업 1·조직 단위 1에 user01을 영역 1 담당으로 배정한 과정을 만든다.
export async function createCourse(
  admin: Session,
  { key, startDate, endDate, name }: { key: string; startDate: string; endDate: string; name?: string },
) {
  const created = await json<{ course: any; generatedTaskCount: number }>(
    await admin.send('POST', 'api/admin/courses', {
      businessId: seed.business.id,
      externalKey: key,
      name: name ?? `E2E 과정 ${key}`,
      startDate,
      endDate,
      capacity: 20,
      orgUnitId: seed.org.org1.id,
      assignees: [{ areaId: seed.area.area1.id, userIds: [seed.user.user01] }],
    }),
    201,
    '과정 등록',
  );
  return created;
}

export async function courseTasks(session: Session, courseId: string) {
  const page = await json<{ items: any[]; totalElements: number }>(
    await session.get(`api/courses/${courseId}/tasks?size=100`),
    200,
    '과정 할 일 조회',
  );
  return page.items;
}
