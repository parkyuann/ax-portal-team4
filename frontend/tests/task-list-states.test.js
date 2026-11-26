import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';

let server;
let AssigneeCourseTasks;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AssigneeCourseTasks } = await server.ssrLoadModule('/src/features/assignee/AssigneeCourseTasks.tsx'));
});
after(async () => {
  await server?.close();
});

const tasks = [
  { id: '1', title: '이전 조회 업무', course: '과정 1', area: '영역 1', dueDate: '2026-11-04', status: '진행 중' },
];
test('목록 로딩 중 이전 업무와 처리 버튼을 노출하지 않는다', () => {
  const html = renderToStaticMarkup(createElement(AssigneeCourseTasks, { tasks, state: 'loading', onViewAll() {} }));
  assert.ok(html.includes('role="status"'));
  assert.ok(html.includes('할 일 목록을 불러오는 중입니다.'));
  assert.ok(!html.includes('이전 조회 업무'));
  assert.ok(!html.includes('완료 제출'));
});
test('목록 오류 시 빈 결과 대신 오류와 재시도를 표시한다', () => {
  const html = renderToStaticMarkup(
    createElement(AssigneeCourseTasks, { tasks, state: 'error', onRetry() {}, onViewAll() {} }),
  );
  assert.ok(html.includes('role="alert"'));
  assert.ok(html.includes('다시 시도'));
  assert.ok(!html.includes('이전 조회 업무'));
  assert.ok(!html.includes('표시할 할 일이 없습니다.'));
});
