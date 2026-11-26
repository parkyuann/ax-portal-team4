import test, { afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { authApi } from '../src/features/auth/authApi.ts';
import { apiLeaderData } from '../src/features/leader/leaderData.ts';
import { clearCsrfToken } from '../src/shared/api/http.ts';
import { assigneeLabel, toTaskView, taskApi } from '../src/features/tasks/taskApi.ts';
import { userApi } from '../src/features/users/userApi.ts';
const originalFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = originalFetch;
  clearCsrfToken();
});
const json = (value, status = 200) =>
  new Response(JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } });

test('TSK06 uses session, CSRF, encoded task ID, server version and caller retry key', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return json(url.endsWith('/config') ? { mode: 'DEMO', csrfToken: 'test-token' } : { version: 8 });
  };
  await authApi.config();
  await taskApi.review('task/1', 7, 'same-action-key');
  await taskApi.review('task/1', 7, 'same-action-key');
  for (const call of calls.slice(1)) {
    assert.equal(call.url, '/api/tasks/task%2F1/review');
    assert.equal(call.options.credentials, 'same-origin');
    assert.equal(call.options.headers.get('X-CSRF-Token'), 'test-token');
    assert.equal(call.options.headers.get('Idempotency-Key'), 'same-action-key');
    assert.deepEqual(JSON.parse(call.options.body), { version: 7 });
  }
});

test('HOM03 pages are queried with compatible action/reviewState; repeated task detail is fetched once', async () => {
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(url);
    return json(
      url.includes('completion-logs')
        ? {
            items: [
              { id: 'log1', taskId: 't1' },
              { id: 'log2', taskId: 't1' },
            ],
            page: 2,
            size: 6,
            totalElements: 8,
            totalPages: 2,
          }
        : {
            task: {
              id: 't1',
              status: 'DONE',
              shiftReasons: [],
              version: 3,
              courseName: '과정 1',
              needsReview: true,
              reviewedAt: null,
            },
            logs: [],
          },
    );
  };
  const source = apiLeaderData('business/1');
  const result = await source.reviews('PENDING', 2, new AbortController().signal);
  assert.equal(result.items.length, 2);
  assert.equal(result.items[0].version, 3);
  assert.equal(calls.filter((url) => url.includes('/tasks/')).length, 1);
  assert.match(calls[0], /businessId=business%2F1/);
  assert.match(calls[0], /action=COMPLETE/);
  assert.match(calls[0], /reviewState=PENDING/);
  calls.length = 0;
  await source.reviews('CANCEL', 1, new AbortController().signal);
  assert.match(calls[0], /action=CANCEL/);
  assert.ok(!calls[0].includes('reviewState'));
});

test('API failures never turn into mock success or empty data', async () => {
  for (const [status, code] of [
    [401, 'UNAUTHENTICATED'],
    [403, 'FORBIDDEN'],
    [404, 'NOT_FOUND'],
    [409, 'VERSION_CONFLICT'],
    [500, 'INTERNAL_ERROR'],
  ]) {
    globalThis.fetch = async () => json({ error: { code } }, status);
    await assert.rejects(
      apiLeaderData('b').home(new AbortController().signal),
      (error) => error.status === status && error.code === code,
    );
  }
});

test('USR03/05 preserve preregistered scope and version; rejection reason is trimmed', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return json(url.endsWith('/config') ? { mode: 'DEMO', csrfToken: 'test-token' } : {});
  };
  await authApi.config();
  const body = {
    roles: [{ role: 'ASSIGNEE', scopeType: 'ORG_UNIT', scopeId: 'org1' }],
    orgUnitId: 'org1',
    areaIds: ['a1', 'a2'],
    version: 4,
  };
  await userApi.approve('user/1', body);
  await userApi.reject('user/1', '  예시 사유  ', 4);
  assert.equal(calls[1].url, '/api/users/user%2F1/approve');
  assert.deepEqual(JSON.parse(calls[1].options.body), body);
  assert.deepEqual(JSON.parse(calls[2].options.body), { reason: '예시 사유', version: 4 });
  assert.ok(calls.every((call) => !call.url.includes('/admin/users')));
});

test('DTO adapter retains permission denial, task snapshot dates, review state and logs', () => {
  const logs = [{ action: 'CANCEL', memo: '취소 사유' }];
  const task = toTaskView({
    task: {
      id: 't',
      title: '업무 1',
      courseName: '과정 1',
      areaId: 'a',
      dueDate: '2026-11-16',
      rawDate: '2026-11-17',
      shiftReasons: ['PUBLIC_HOLIDAY'],
      status: 'DONE',
      needsReview: true,
      reviewedAt: null,
      permissions: { canReview: false },
    },
    logs,
  });
  assert.equal(task.status, '승인 대기');
  assert.equal(task.permissions.canReview, false);
  assert.equal(task.rawDate, '2026-11-17');
  assert.equal(task.shiftReason, '공휴일');
  assert.equal(task.logs, logs);
});

test('F05 shift reason codes are shown in Korean, never as raw codes', () => {
  const view = (codes) =>
    toTaskView({
      task: { id: 't', status: 'TODO', deadlineState: 'NORMAL', shiftReasons: codes, permissions: {} },
      logs: [],
    }).shiftReason;
  assert.equal(view(['PUBLIC_HOLIDAY']), '공휴일');
  assert.equal(view(['SATURDAY', 'SUNDAY']), '토요일 · 일요일');
  assert.equal(view(['COMPANY_HOLIDAY']), '회사 휴무일');
  assert.equal(view(['UNKNOWN_CODE']), '휴무일');
  assert.equal(view([]), '');
});

test('#221 할 일 상세 담당자 칸: 리더·관리자는 USR02로 배정된 담당자 이름을 채우고 사람마다 한 번만 조회한다', async () => {
  const calls = [];
  const task = {
    id: 't1',
    title: '업무 1',
    courseName: '과정 1',
    areaId: 'a',
    assigneeIds: ['u1', 'u2'],
    shiftReasons: [],
    status: 'TODO',
    deadlineState: 'NORMAL',
    needsReview: false,
    reviewedAt: null,
    version: 2,
  };
  globalThis.fetch = async (url) => {
    calls.push(url);
    if (url === '/api/users/u1') return json({ id: 'u1', name: '예시 담당자 1' });
    if (url === '/api/users/u2') return json({ error: { code: 'FORBIDDEN' } }, 403);
    return json({ task, logs: [] });
  };
  const source = apiLeaderData('b');
  const first = await source.detail('t1', new AbortController().signal);
  assert.equal(first.task.assigneeName, '예시 담당자 1 외 1명');
  await source.detail('t1', new AbortController().signal);
  assert.equal(calls.filter((url) => url === '/api/users/u1').length, 1);
});

test('#221 담당자 칸 문구: 이름을 모르면 비워 두고, 배정이 없으면 미배정이다', () => {
  const names = new Map([['u1', '예시 담당자 1']]);
  assert.equal(assigneeLabel(['u1'], names), '예시 담당자 1');
  assert.equal(assigneeLabel(['u9'], names), undefined);
  assert.equal(assigneeLabel([], names), '미배정');
  assert.equal(toTaskView({ task: { id: 't', shiftReasons: [], status: 'TODO' }, logs: [] }).assigneeName, undefined);
});
