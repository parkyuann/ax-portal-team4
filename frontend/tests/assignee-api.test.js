import test from 'node:test';
import assert from 'node:assert/strict';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { assigneeApi, assigneeTaskView } from '../src/features/assignee/assigneeApi.ts';
import { leaderDocumentApi } from '../src/features/leader/leaderDocuments.ts';
import { authApi, request } from '../src/features/auth/authApi.ts';
import { assigneeHandlers } from '../src/mocks/assigneeHandlers.ts';
import { koreaDate } from '../src/features/tasks/taskOverview.ts';

test('담당자 API의 완료·취소·리더 확인 해제 및 충돌 재조회', async () => {
  const origin = 'http://assignee.test';
  const api = origin + '/api';
  const server = setupServer(
    http.get(api + '/home/assignee', ({ request }) => {
      const business = new URL(request.url).searchParams.get('businessId');
      if (business === 'seed-business') return;
      if (business === 'unavailable') return HttpResponse.json({ error: { code: 'NOT_FOUND' } }, { status: 404 });
      return HttpResponse.json({ error: { code: 'INTERNAL_ERROR' } }, { status: 500 });
    }),
    http.get(api + '/tasks/my', ({ request }) => new URL(request.url).searchParams.get('businessId') === 'other-business'
      ? HttpResponse.json({ items: [], totalPages: 0 }) : undefined),
    ...assigneeHandlers(api, 'seed-business'),
    http.get(api + '/auth/config', () => HttpResponse.json({ mode: 'DEMO', csrfToken: 'test-csrf' })),
  );
  const originalFetch = globalThis.fetch;
  server.listen({ onUnhandledRequest: 'error' });
  const interceptedFetch = globalThis.fetch;
  globalThis.fetch = (path, options) => interceptedFetch(new URL(path, origin), options);
  const signal = new AbortController().signal;
  try {
    await authApi.config();
    const home = await assigneeApi.homeSummary('seed-business', signal);
    assert.equal(home.counts.overdue, 1);
    assert.equal(home.courses.length, 3);
    await assert.rejects(assigneeApi.homeSummary('unavailable', signal), { status: 404, code: 'NOT_FOUND' });
    await assert.rejects(assigneeApi.homeSummary('error', signal), { status: 500 });
    const tasks = await assigneeApi.tasks('seed-business', signal);
    assert.equal(tasks.length, 13);
    assert.deepEqual(await assigneeApi.tasks('other-business', signal), []);

    const demo = await request('/dev/assignee-demo?businessId=seed-business');
    assert.equal(demo.courses.length, 3);
    assert.equal(demo.schedules.length, 2);
    assert.equal(demo.notifications.length, 3);
    const course = await assigneeApi.course(demo.courses[0].id, signal);
    assert.equal(course.name, demo.courses[0].name);
    const courseTasks = await assigneeApi.courseTasks(course.id, 1, signal);
    assert.equal(courseTasks.size, 6);
    assert.ok(courseTasks.items.length > 0 && courseTasks.items.every(task => task.courseId === course.id));
    assert.ok(courseTasks.items.some(task => task.dueDate === null));
    assert.deepEqual((await assigneeApi.courseTasks(course.id, 2, signal)).items, []);
    const search = { status: 'DONE', q: '검증용 업무', courseId: demo.courses[0].id, size: 1 };
    const courseNameSearch = await assigneeApi.taskPage('seed-business', { ...search, q: course.name, page: 1 }, signal);
    assert.equal(courseNameSearch.totalElements, 0);
    const first = await assigneeApi.taskPage('seed-business', { ...search, page: 1 }, signal);
    const second = await assigneeApi.taskPage('seed-business', { ...search, page: 2 }, signal);
    assert.equal(first.totalElements, 2);
    assert.equal(first.items[0].id, 'msw-task-reviewed');
    assert.equal(second.items[0].id, 'msw-task-수료 자료 검토');
    const today = koreaDate();
    const todayTasks = await assigneeApi.todayTasks('seed-business', today, signal);
    assert.equal(todayTasks.length, 3);
    assert.ok(todayTasks.every(task => task.status === 'TODO' && task.dueDate === today));
    const documents = await leaderDocumentApi.list('seed-business', '체크리스트', 1);
    assert.equal(documents.totalElements, 1);
    const document = await leaderDocumentApi.detail(documents.items[0].id);
    const pdf = await leaderDocumentApi.file(document.id);
    assert.equal(pdf.type, 'application/pdf');
    assert.ok((await pdf.text()).startsWith('%PDF-1.4'));

    const task = await assigneeApi.detail('msw-task-today');
    const done = await assigneeApi.change(task.task, 'complete', ' 메모 ');
    assert.equal(done.status, 'DONE');
    assert.equal(done.version, task.task.version + 1);
    assert.equal((await assigneeApi.todayTasks('seed-business', today, signal)).length, 2);
    assert.equal((await assigneeApi.detail(task.task.id)).logs[0].memo, '메모');
    await assert.rejects(assigneeApi.change(task.task, 'complete', ''), { status: 409 });
    assert.equal((await assigneeApi.detail(task.task.id)).logs.length, 1);

    const reviewed = await assigneeApi.detail('msw-task-reviewed');
    assert.equal(assigneeTaskView(reviewed, koreaDate(), new Map()).status, '완료 · 리더 확인');
    await assert.rejects(assigneeApi.change(reviewed.task, 'cancel', '  '), { status: 422 });
    const cancelled = await assigneeApi.change(reviewed.task, 'cancel', '취소 사유');
    assert.equal(cancelled.status, 'TODO');
    assert.equal(cancelled.reviewedAt, null);
    assert.equal((await assigneeApi.homeSummary('seed-business', signal)).counts.overdue, 2);
    assert.deepEqual((await assigneeApi.detail(reviewed.task.id)).logs.map(log => log.action),
      ['COMPLETE', 'REVIEW', 'CANCEL']);

    const conflict = await assigneeApi.detail('msw-task-conflict');
    await assert.rejects(assigneeApi.change(conflict.task, 'complete', ''), { status: 409 });
    assert.equal((await assigneeApi.detail(conflict.task.id)).task.version, 2);
    for (const [name, status] of [['forbidden', 403], ['server-error', 500]]) {
      const failed = await assigneeApi.detail('msw-task-' + name);
      await assert.rejects(assigneeApi.change(failed.task, 'complete', ''), { status });
      assert.equal((await assigneeApi.detail(failed.task.id)).task.version, 1);
    }
  } finally {
    globalThis.fetch = interceptedFetch;
    server.close();
    globalThis.fetch = originalFetch;
  }
});
