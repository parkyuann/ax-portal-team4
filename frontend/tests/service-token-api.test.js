import test from 'node:test';
import assert from 'node:assert/strict';
import { apiClientHandlers } from '../src/mocks/apiClientHandler.ts';

test('OPS06–08와 INT01 목업에서 발급 → 호출 → 폐기 → 401을 검증한다', async t => {
  const origin = 'http://localhost';
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async request => {
    assert.equal(new URL(request.url).pathname, '/api/me');
    const role = request.headers.get('Cookie') === 'demo=admin' ? 'ADMIN' : 'VIEWER';
    return Response.json({
      user: { id: '1', status: 'ACTIVE', roles: [{ id: '1', role, businessId: '1' }] },
      availableBusinesses: [{ id: '1', name: '사업 1' }],
      activeBusinessId: '1', activeRoleAssignmentId: '1',
    });
  };
  t.after(() => { globalThis.fetch = originalFetch; });
  async function send(url, options) {
    const request = new Request(url, options);
    for (const handler of apiClientHandlers) {
      const result = await handler.run({ request, requestId: crypto.randomUUID(), resolutionContext: { baseUrl: origin } });
      if (result?.response) return result.response;
    }
    assert.fail('MSW 핸들러를 찾을 수 없습니다.');
  }

  const endpoint = origin + '/api/admin/api-clients';
  const admin = { Cookie: 'demo=admin', 'X-CSRF-Token': 'demo-csrf', 'Content-Type': 'application/json' };
  const valid = { name: '현황 화면', scope: 'READ', businessIds: ['1'] };
  const issue = (body, headers = admin) => send(endpoint, { method: 'POST', headers, body: JSON.stringify(body) });
  async function expectError(response, status, code) {
    assert.equal(response.status, status);
    assert.equal((await response.json()).error.code, code);
  }

  await expectError(await issue(valid, { Cookie: admin.Cookie }), 403, 'CSRF_INVALID');
  await expectError(await issue(valid, { ...admin, Cookie: 'demo=viewer' }), 403, 'FORBIDDEN');
  for (const body of [{ name: ' ' }, { name: 'a'.repeat(201) }, { businessIds: [] }, { businessIds: ['999'] }, { scope: 'WRITE' }]) {
    await expectError(await issue({ ...valid, ...body }), 422, 'VALIDATION_ERROR');
  }
  for (const query of ['page=0', 'page=1.5', 'size=101', 'size=']) {
    await expectError(await send(endpoint + '?' + query, { headers: admin }), 400, 'INVALID_QUERY');
  }

  const issued = await issue(valid);
  assert.equal(issued.status, 201);
  assert.equal(issued.headers.get('Cache-Control'), 'no-store');
  const { client, token } = await issued.json();
  assert.match(token, /^axp_/);
  assert.deepEqual(client.businessIds, ['1']);
  const bearer = { Authorization: 'Bearer ' + token };
  const summary = (businessId = '1') => send(origin + '/api/integration/courses/DEMO-COURSE/summary?businessId=' + businessId, { headers: bearer });
  await expectError(await send(endpoint, { headers: bearer }), 401, 'WRONG_AUTH_TYPE');
  await expectError(await summary('2'), 403, 'FORBIDDEN');
  assert.equal((await summary()).status, 200);
  const revoke = id => send(endpoint + '/' + id, { method: 'DELETE', headers: admin });
  await expectError(await revoke('999'), 404, 'NOT_FOUND');
  assert.equal((await revoke(client.id)).status, 204);
  await expectError(await summary(), 401, 'TOKEN_REVOKED');
  assert.equal((await revoke(client.id)).status, 204);

  const listed = await (await send(endpoint, { headers: admin })).text();
  assert.ok(!listed.includes(token));
  assert.ok(!listed.includes('"hash"'));
  const row = JSON.parse(listed).items.find(row => row.id === client.id);
  assert.ok(row.revokedAt);
  assert.ok(row.lastUsedAt);
});
