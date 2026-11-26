import test, { afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { sessionRecheckIntervalMs, shouldRecheckSession } from '../src/features/auth/authApi.ts';
import { clearCsrfToken, request, setCsrfToken } from '../src/shared/api/http.ts';

// authApi를 불러오면 공통 request에 CSRF 토큰 갱신 함수(/auth/config)가 등록된다.
const originalFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = originalFetch;
  clearCsrfToken();
});
const json = (value, status = 200) =>
  new Response(JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } });

test('토큰이 없는 변경 요청은 /auth/config를 한 번 받은 뒤 그 토큰으로 보낸다', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, token: options.headers.get('X-CSRF-Token') });
    return url.endsWith('/auth/config') ? json({ mode: 'DEMO', csrfToken: 'fresh' }) : json({ ok: true });
  };
  clearCsrfToken();
  await Promise.all([request('/a', { method: 'POST', body: {} }), request('/b', { method: 'PATCH', body: {} })]);
  assert.equal(calls.filter((call) => call.url.endsWith('/auth/config')).length, 1);
  assert.deepEqual(
    calls.filter((call) => !call.url.endsWith('/auth/config')).map((call) => call.token),
    ['fresh', 'fresh'],
  );
});

test('토큰이 있으면 변경 요청 전에 /auth/config를 부르지 않는다', async () => {
  const calls = [];
  globalThis.fetch = async (url) => {
    calls.push(url);
    return json({ ok: true });
  };
  setCsrfToken('kept');
  await request('/a', { method: 'POST', body: {} });
  assert.deepEqual(calls, ['/api/a']);
});

test('CSRF_INVALID면 토큰을 다시 받아 한 번만 재시도한다', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, token: options.headers.get('X-CSRF-Token') });
    if (url.endsWith('/auth/config')) return json({ mode: 'DEMO', csrfToken: 'renewed' });
    return options.headers.get('X-CSRF-Token') === 'renewed'
      ? json({ saved: true })
      : json({ error: { code: 'CSRF_INVALID', message: 'invalid' } }, 403);
  };
  setCsrfToken('stale');
  assert.deepEqual(await request('/a', { method: 'POST', body: { value: 1 } }), { saved: true });
  assert.deepEqual(
    calls.map((call) => [call.url, call.token]),
    [
      ['/api/a', 'stale'],
      ['/api/auth/config', null],
      ['/api/a', 'renewed'],
    ],
  );
});

test('재시도도 CSRF_INVALID면 더 반복하지 않고 오류를 그대로 전달한다', async () => {
  let posts = 0;
  globalThis.fetch = async (url) => {
    if (url.endsWith('/auth/config')) return json({ mode: 'DEMO', csrfToken: 'renewed' });
    posts++;
    return json({ error: { code: 'CSRF_INVALID' } }, 403);
  };
  setCsrfToken('stale');
  await assert.rejects(request('/a', { method: 'POST', body: {} }), { status: 403, code: 'CSRF_INVALID' });
  assert.equal(posts, 2);
});

test('GET과 다른 403(권한 없음)은 재시도하지 않는다', async () => {
  let calls = 0;
  globalThis.fetch = async () => {
    calls++;
    return json({ error: { code: 'FORBIDDEN' } }, 403);
  };
  setCsrfToken('kept');
  await assert.rejects(request('/a', { method: 'POST', body: {} }), { code: 'FORBIDDEN' });
  await assert.rejects(request('/b'), { code: 'FORBIDDEN' });
  assert.equal(calls, 2);
});

test('창 포커스 재확인은 마지막 확인 후 일정 시간이 지났을 때만 한다', () => {
  assert.equal(shouldRecheckSession(1_000, 1_000 + sessionRecheckIntervalMs - 1), false);
  assert.equal(shouldRecheckSession(1_000, 1_000 + sessionRecheckIntervalMs), true);
  assert.equal(shouldRecheckSession(0), true);
});
