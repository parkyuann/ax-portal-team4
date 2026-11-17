import test, { afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { authApi, createAuthPayload, getDestination, loginWithApplication, request, activeRole, rolesForBusiness, getAuthRedirect } from '../src/features/auth/authApi.ts';
import { previewContext } from '../src/features/auth/preview.ts';

const originalFetch = globalThis.fetch;
afterEach(() => { globalThis.fetch = originalFetch; });
const json = (value, status = 200) => new Response(JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } });

test('백엔드 연결 실패의 빈 응답과 HTML 오류는 서버 연결 안내로 구분한다', async () => {
  for (const status of [502, 503, 504]) {
    for (const body of ['', '<html>upstream unavailable</html>']) {
      globalThis.fetch = async () => new Response(body, { status });
      await assert.rejects(authApi.config(), err => err.status === status && err.code === 'SERVICE_UNAVAILABLE' && /운영 담당자/.test(err.message));
    }
  }
});

test('가입 대기·거절·이용 중지·역할 미배정을 구분하고 알 수 없는 상태를 거부한다', () => {
  for (const [preview, expected] of [['pending', 'PENDING'], ['rejected', 'REJECTED'], ['inactive', 'INACTIVE'], ['active', 'WORKSPACE'], ['unassigned', 'UNASSIGNED']]) {
    assert.equal(getDestination(previewContext(preview)), expected);
  }
  assert.throws(() => getDestination({ user: { status: 'UNKNOWN' } }), /가입 상태/);
  assert.throws(() => getDestination(null), /가입 상태/);
});

test('재신청은 문서 경로로 버전만 보내며 세션 쿠키·CSRF를 사용한다', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return url.endsWith('/config') ? json({ mode: 'DEMO', csrfToken: 'test-csrf' }) : json({ status: 'PENDING', version: 2 });
  };
  await authApi.config();
  await authApi.reapply({ version: 1 });
  assert.equal(calls[1].url, '/api/me/application/reapply');
  assert.equal(calls[1].options.method, 'POST');
  assert.equal(calls[1].options.headers.get('X-CSRF-Token'), 'test-csrf');
  assert.equal(calls[1].options.credentials, 'same-origin');
  assert.deepEqual(JSON.parse(calls[1].options.body), { version: 1 });
});

test('상태 충돌·세션 만료는 성공으로 취급하지 않고 호출자에게 전달한다', async () => {
  for (const [status, code] of [[409, 'VERSION_CONFLICT'], [401, 'SESSION_EXPIRED']]) {
    globalThis.fetch = async () => json({ error: { code } }, status);
    await assert.rejects(authApi.me(), (err) => err.status === status && err.code === code);
  }
});

test('서버 내부 오류 원문을 사용자에게 노출하지 않는다', async () => {
  globalThis.fetch = async () => json({ error: { code: 'INTERNAL_ERROR', message: 'private-stack-example' } }, 500);
  await assert.rejects(authApi.me(), (err) => !err.message.includes('private-stack-example'));
});

test('HTML 응답·잘못된 인증 설정·네트워크 단절을 처리한다', async () => {
  globalThis.fetch = async () => new Response('<html>not API</html>');
  await assert.rejects(authApi.me(), (err) => err.code === 'INVALID_RESPONSE');
  globalThis.fetch = async () => json({ mode: 'UNKNOWN' });
  await assert.rejects(authApi.config(), (err) => err.code === 'INVALID_CONFIG');
  globalThis.fetch = async () => { throw new TypeError('fetch failed'); };
  await assert.rejects(authApi.me(), (err) => err.code === 'NETWORK_ERROR');
});

test('로그아웃은 204 본문을 파싱하지 않으며 조회 취소를 보존한다', async () => {
  globalThis.fetch = async () => json({ mode: 'DEMO', csrfToken: 'test-csrf' });
  await authApi.config();
  globalThis.fetch = async () => new Response(null, { status: 204 });
  assert.equal(await authApi.logout(), undefined);
  globalThis.fetch = async () => { throw new DOMException('aborted', 'AbortError'); };
  await assert.rejects(request('/me'), (err) => err.name === 'AbortError');
});

test('DB 조회 및 자동 신청 진입은 로그인 API 하나를 사용한다', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return url.endsWith('/config') ? json({ mode: 'DEMO', csrfToken: 'test-csrf' }) : json({ user: { status: 'PENDING', roles: [] } });
  };
  await authApi.config();
  await authApi.login({ email: 'user@example.com', name: '예시 사용자' });
  assert.equal(calls[1].url, '/api/auth/login');
  assert.equal(calls[1].options.headers.get('X-CSRF-Token'), 'test-csrf');
  assert.equal(calls[1].options.credentials, 'same-origin');
  assert.equal(authApi.register, undefined);
});

test('로그인에서 소속·비밀번호·역할을 전송하지 않아 DB 기준을 우회하지 않는다', () => {
  const values = { email: ' user@example.com ', name: ' 예시 사용자 ', orgUnitId: 'org-example', password: 'do-not-send', role: 'ADMIN' };
  assert.deepEqual(createAuthPayload(values), { email: 'user@example.com', name: '예시 사용자' });
});

test('입력한 이름·이메일로 로그인한 뒤 DB 신청 정보로 승인 화면을 채운다', async () => {
  const calls = [];
  const application = { status: 'PENDING', orgUnit: { id: 'org-db', name: '조직 단위 2' }, requestedRole: 'ASSIGNEE', version: 1 };
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    if (url.endsWith('/config')) return json({ mode: 'DEMO', csrfToken: 'test-csrf' });
    if (url.endsWith('/login')) return json({ user: { name: '예시 사용자', email: 'user@example.com', status: 'PENDING', roles: [] } });
    if (url.endsWith('/application')) return json(application);
    throw new Error('예상하지 못한 API');
  };
  const result = await loginWithApplication({ name: ' 예시 사용자 ', email: ' user@example.com ', orgUnitId: 'do-not-use' });
  assert.deepEqual(JSON.parse(calls[1].options.body), { name: '예시 사용자', email: 'user@example.com' });
  assert.equal(result.context.user.email, 'user@example.com');
  assert.deepEqual(result.application, application);
  assert.equal(calls.filter((call) => call.options.method === 'POST').length, 1);
});

const role = (id, businessId, scopeType = 'ORG_UNIT') => ({ id, role: 'LEADER', businessId, scopeType, scopeId: '3' });
test('사업별 역할 필터는 다른 사업의 역할과 잘못된 null 범위를 제외한다', () => {
  const context = { user: { roles: [role('a', '1'), role('b', '2'), role('c', null, 'GLOBAL'), role('d', null)] } };
  assert.deepEqual(rolesForBusiness(context, '1').map(r => r.id), ['a', 'c']);
});
test('활성 역할은 허용 사업·배정 ID·사업 범위를 모두 만족해야 한다', () => {
  const context = { user: { status: 'ACTIVE', roles: [role('a', '1'), role('b', '2')] }, availableBusinesses: [{ id: '1' }], activeBusinessId: '1', activeRoleAssignmentId: 'a' };
  assert.equal(activeRole(context).id, 'a');
  for (const patch of [{ activeRoleAssignmentId: 'b' }, { activeRoleAssignmentId: null }, { activeBusinessId: '3' }]) {
    assert.equal(activeRole({ ...context, ...patch }), undefined);
    assert.equal(getDestination({ ...context, ...patch }), 'UNASSIGNED');
  }
});
test('컨텍스트 전환은 역할 배정 ID와 사업 ID를 PATCH로 전송한다', async () => {
  const calls = [];
  globalThis.fetch = async (url, options) => { calls.push({url, options}); return json(url.endsWith('/config') ? {mode:'DEMO',csrfToken:'new-token'} : {user:{status:'ACTIVE'}}); };
  await authApi.config(); await authApi.context({businessId:'1',roleAssignmentId:'7'});
  assert.equal(calls[1].url, '/api/me/context'); assert.equal(calls[1].options.method,'PATCH');
  assert.deepEqual(JSON.parse(calls[1].options.body),{businessId:'1',roleAssignmentId:'7'});
  assert.equal(calls[1].options.headers.get('X-CSRF-Token'),'new-token');
});

test('계정 불일치·비활성·통신 실패 안내를 구분한다', async () => {
  for (const [status, code, message] of [[401, 'EMPLOYEE_NOT_FOUND', /등록된 사용자/], [403, 'USER_INACTIVE', /이용이 중지/]]) {
    globalThis.fetch = async () => json({error:{code}},status);
    await assert.rejects(authApi.login({email:'user@example.com',name:'예시 사용자'}), err => err.code===code && message.test(err.message));
  }
  globalThis.fetch = async () => { throw Error('offline'); };
  await assert.rejects(authApi.me(),err=>err.code==='NETWORK_ERROR' && /서비스에 연결/.test(err.message));
});

test('유효한 세션의 같은 업무 경로는 재이동하지 않고 상태가 바뀔 때만 이동한다', () => {
  const context = { user: { status: 'ACTIVE', roles: [role('a', '1')] }, availableBusinesses: [{ id: '1' }], activeBusinessId: '1', activeRoleAssignmentId: 'a' };
  assert.equal(getAuthRedirect(context, '/workspace'), null);
  assert.equal(getAuthRedirect(context, '/login'), '/workspace');
  for (const status of ['PENDING', 'REJECTED', 'INACTIVE']) {
    assert.equal(getAuthRedirect({ ...context, user: { ...context.user, status } }, '/workspace'), '/approval');
    assert.equal(getAuthRedirect({ ...context, user: { ...context.user, status } }, '/approval'), null);
  }
  assert.equal(getAuthRedirect({ ...context, activeRoleAssignmentId: null }, '/workspace'), '/approval');
});
