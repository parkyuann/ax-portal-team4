import test from 'node:test';
import assert from 'node:assert/strict';
import { authApi } from '../src/features/auth/authApi.ts';
import { listNotifications, readNotifications } from '../src/shared/layout/notificationApi.ts';
import { clearCsrfToken } from '../src/shared/api/http.ts';

test('NTF01 sends the unread filter and page, and uses the server count across pages', async (t) => {
  const controller = new AbortController();
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    assert.equal(path, '/api/me/notifications?page=2&unreadOnly=true');
    assert.equal(options.signal, controller.signal);
    return Response.json({
      items: [
        {
          id: '42',
          kind: 'APPROVED',
          title: '업무 확인',
          description: null,
          createdAt: '2026-11-26T02:00:00Z',
          read: false,
        },
      ],
      totalPages: 2,
      unreadCount: 21,
    });
  });
  const result = await listNotifications(2, true, controller.signal);
  assert.equal(result.unreadCount, 21);
  assert.equal(result.totalPages, 2);
  assert.deepEqual(
    result.items.map(({ id, kind, title, description, read }) => ({ id, kind, title, description, read })),
    [{ id: '42', kind: 'approved', title: '업무 확인', description: undefined, read: false }],
  );
  assert.match(result.items[0].time, /11:00/);
});

test('NTF02 sends either selected IDs or all, with the session CSRF token', async (t) => {
  t.after(clearCsrfToken);
  const bodies = [];
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test-csrf' });
    assert.equal(path, '/api/me/notifications/read');
    assert.equal(options.method, 'POST');
    assert.equal(options.headers.get('X-CSRF-Token'), 'test-csrf');
    bodies.push(JSON.parse(options.body));
    if (bodies.length === 3) return Response.json({ code: 'VALIDATION_ERROR' }, { status: 422 });
    return Response.json({ readCount: 1 });
  });
  await authApi.config();
  assert.deepEqual(await readNotifications(['42']), { readCount: 1 });
  assert.deepEqual(await readNotifications(), { readCount: 1 });
  await assert.rejects(readNotifications([]), { status: 422 });
  assert.deepEqual(bodies, [{ ids: ['42'] }, { all: true }, { ids: [] }]);
});
