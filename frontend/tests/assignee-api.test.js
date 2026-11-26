import test from 'node:test';
import assert from 'node:assert/strict';
import { assigneeApi } from '../src/features/assignee/assigneeApi.ts';
import { authApi } from '../src/features/auth/authApi.ts';
import { clearCsrfToken } from '../src/shared/api/http.ts';

test('담당자 API는 사업별 업무를 페이지 단위로 요청한다', async (t) => {
  const fetch = t.mock.method(globalThis, 'fetch', async (path, options) => {
    const url = new URL(path, 'http://localhost');
    assert.equal(url.pathname, '/api/tasks/my');
    assert.equal(url.searchParams.get('businessId'), 'business-1');
    assert.equal(url.searchParams.get('size'), '100');
    assert.equal(options.signal, signal);
    return Response.json({ items: [{ id: url.searchParams.get('page') }], totalPages: 2 });
  });
  const signal = new AbortController().signal;

  assert.deepEqual(await assigneeApi.tasks('business-1', signal), [{ id: '1' }, { id: '2' }]);
  assert.equal(fetch.mock.callCount(), 2);
});

test('담당자 완료·취소 요청은 CSRF와 버전을 전달하고 서버 오류를 유지한다', async (t) => {
  t.after(clearCsrfToken);
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test-csrf' });

    const action = path === '/api/tasks/task-1/complete' ? 'complete' : 'cancel';
    assert.equal(path, '/api/tasks/task-1/' + action);
    assert.equal(options.method, 'POST');
    assert.equal(options.headers.get('X-CSRF-Token'), 'test-csrf');
    assert.ok(options.headers.get('Idempotency-Key'));
    assert.deepEqual(JSON.parse(options.body), { version: 1, memo: '사유' });
    return action === 'complete'
      ? Response.json({ id: 'task-1', status: 'DONE', version: 2 })
      : Response.json({ error: { code: 'CONFLICT' } }, { status: 409 });
  });
  await authApi.config();
  const task = { id: 'task-1', version: 1 };

  assert.equal((await assigneeApi.change(task, 'complete', ' 사유 ')).status, 'DONE');
  await assert.rejects(assigneeApi.change(task, 'cancel', ' 사유 '), { status: 409, code: 'CONFLICT' });
});

test('#221 담당자 할 일 상세는 배정 목록의 본인 이름을 담당자 칸에 표시한다', async () => {
  const { assigneeTaskView } = await import('../src/features/assignee/assigneeApi.ts');
  const task = {
    id: 't1',
    title: '업무 1',
    courseName: '과정 1',
    courseId: 'c1',
    areaId: 'a1',
    assigneeIds: ['me'],
    shiftReasons: [],
    status: 'TODO',
    deadlineState: 'NORMAL',
    dueDate: null,
    needsReview: false,
    reviewedAt: null,
  };
  const view = assigneeTaskView({ task, logs: [] }, '2026-11-26', new Map([['a1', '영역 1']]), {
    id: 'me',
    name: '예시 사용자',
  });
  assert.equal(view.assigneeName, '예시 사용자');
  assert.equal(view.area, '영역 1');
});
