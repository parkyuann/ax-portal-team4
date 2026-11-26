import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, AssigneeHome, AssigneeCourseTasks, WorkspaceLayout, DesignSystemProvider, seed;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AssigneeHome } = await server.ssrLoadModule('/src/features/assignee/AssigneeHome.tsx'));
  ({ AssigneeCourseTasks } = await server.ssrLoadModule('/src/features/assignee/AssigneeCourseTasks.tsx'));
  ({ WorkspaceLayout } = await server.ssrLoadModule('/src/shared/layout/WorkspaceLayout.tsx'));
  ({ DesignSystemProvider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
  ({ assigneeHomeSeed: seed } = await server.ssrLoadModule('/tests/fixtures/assigneeHomeSeed.ts'));
  globalThis.location = new URL('http://localhost/workspace');
});
after(async () => {
  delete globalThis.location;
  await server?.close();
});
const render = (Component, props) =>
  renderToStaticMarkup(createElement(DesignSystemProvider, null, createElement(Component, props)));

test('담당자 레일은 사용자 메뉴를 제외하고 다른 역할의 메뉴는 보존한다', () => {
  const props = { onSectionChange() {}, businesses: [], roles: [] };
  const assignee = render(WorkspaceLayout, { ...props, assignee: true });
  const rail = assignee.match(/<nav[^>]*aria-label="전역 메뉴"[^>]*>([\s\S]*?)<\/nav>/)[1];
  assert.ok(!rail.includes('<span>사용자</span>'));
  assert.ok(rail.indexOf('<span>홈</span>') < rail.indexOf('<span>업무</span>'));
  assert.ok(rail.indexOf('<span>업무</span>') < rail.indexOf('<span>문서</span>'));
  assert.ok(rail.indexOf('<span>문서</span>') < rail.indexOf('<span>설정</span>'));
  assert.ok(assignee.includes('My Portal'));
  assert.ok(render(WorkspaceLayout, props).includes('<span>사용자</span>'));
});

test('내 할 일 서버 화면은 지원되는 필터만 표시하고 구형 대리 탭 주소에서 전체 탭을 연다', () => {
  const previousLocation = globalThis.location;
  globalThis.location = new URL('http://localhost/workspace?tab=delegated&area=1&sort=desc');
  try {
    const html = render(AssigneeCourseTasks, {
      tasks: [],
      server: {
        businessId: '1',
        today: '2026-11-23',
        revision: 0,
        counts: { total: 1, completed: 0, overdue: 0, dueToday: 0 },
        courses: [],
        areas: new Map(),
      },
    });
    assert.match(html, /placeholder="할 일 검색"/);
    assert.match(html, /aria-label="과정 필터"/);
    assert.doesNotMatch(html, /영역 필터|내림차순|오름차순|대리 업무|할 일 또는 과정명 검색/);
    assert.match(html, /aria-selected="true"[^>]*>전체 1/);
    const local = render(AssigneeCourseTasks, { tasks: [] });
    assert.match(local, /할 일 또는 과정명 검색/);
    assert.match(local, /영역 필터/);
    assert.match(local, /대리 업무 0/);
  } finally {
    globalThis.location = previousLocation;
  }
});

test('시안의 기간 공지·지난 날/남은 날·오늘 마감만 표시하며 완료 건은 제외한다', () => {
  const task = {
    id: 'today',
    title: '오늘 업무',
    course: '과정 1',
    area: '영역 1',
    dueDate: '2026-11-17',
    status: '오늘 마감',
  };
  const html = render(AssigneeHome, {
    today: '2026-11-17',
    userName: '예시 사용자',
    content: seed,
    tasks: [
      task,
      { ...task, id: 'old', title: '지연 업무', dueDate: '2026-11-16', overdue: true },
      { ...task, id: 'done', title: '완료한 업무', status: '승인 대기' },
    ],
    onNavigate() {},
    onComplete() {},
    onCancelComplete() {},
  });
  const todayCard = html.match(/<section[^>]*aria-labelledby="assignee-priority-title"[^>]*>([\s\S]*?)<\/section>/)[1];
  assert.ok(todayCard.includes('오늘 업무'));
  assert.ok(!todayCard.includes('지연 업무'));
  assert.ok(!todayCard.includes('완료한 업무'));
  assert.ok(html.includes('기간 공지'));
  assert.ok(html.includes('근무 중'));
  assert.ok(html.includes('지난 날') && html.includes('남은 날'));
  assert.ok(html.includes('18일') && html.includes('6일'));
});
