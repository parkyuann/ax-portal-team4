import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';

let server;
let AssigneeCourseTasks;
let LeaderPendingSubmissions;
let DesignSystemProvider;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AssigneeCourseTasks } = await server.ssrLoadModule('/src/features/assignee/AssigneeCourseTasks.tsx'));
  ({ LeaderPendingSubmissions } = await server.ssrLoadModule('/src/features/leader/LeaderPendingSubmissions.tsx'));
  ({ DesignSystemProvider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); });

test('리더는 조회 전용 제출의 상세만 열 수 있고 승인 가능한 제출은 승인할 수 있다', () => {
  const submission = { course: '과정 1', status: '승인 대기', logs: [{ action: 'COMPLETE', memo: '제출 메모' }] };
  const tasks = [
    { ...submission, id: 'public', title: '공개 업무', permissions: { canReview: false } },
    { ...submission, id: 'own', title: '담당 업무', permissions: { canReview: true } },
  ];
  const html = renderToStaticMarkup(createElement(DesignSystemProvider, null,
    createElement(LeaderPendingSubmissions, { tasks, onReview() {} })));
  assert.ok(html.includes('aria-label="공개 업무 제출 상세 보기"'));
  assert.ok(html.includes('리더 확인을 할 수 없는 업무입니다.'));
  assert.ok(!html.includes('aria-label="공개 업무 리더 확인"'));
  assert.ok(html.includes('aria-label="담당 업무 리더 확인"'));
});

const tasks = [{ id: '1', title: '이전 조회 업무', course: '과정 1', area: '영역 1', dueDate: '2026-11-04', status: '진행 중' }];
test('목록 로딩 중 이전 업무와 처리 버튼을 노출하지 않는다', () => {
  const html = renderToStaticMarkup(createElement(AssigneeCourseTasks, { tasks, state: 'loading', onViewAll() {} }));
  assert.ok(html.includes('role="status"'));
  assert.ok(html.includes('할 일 목록을 불러오는 중입니다.'));
  assert.ok(!html.includes('이전 조회 업무'));
  assert.ok(!html.includes('완료 제출'));
});
test('목록 오류 시 빈 결과 대신 오류와 재시도를 표시한다', () => {
  const html = renderToStaticMarkup(createElement(AssigneeCourseTasks, { tasks, state: 'error', onRetry() {}, onViewAll() {} }));
  assert.ok(html.includes('role="alert"'));
  assert.ok(html.includes('다시 시도'));
  assert.ok(!html.includes('이전 조회 업무'));
  assert.ok(!html.includes('표시할 할 일이 없습니다.'));
});
