import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, WorkspaceLayout, LeaderWorkspace, AsyncLoadState, DesignSystemProvider;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ WorkspaceLayout } = await server.ssrLoadModule('/src/shared/layout/WorkspaceLayout.tsx'));
  ({ LeaderWorkspace } = await server.ssrLoadModule('/src/features/leader/LeaderWorkspace.tsx'));
  ({ AsyncLoadState } = await server.ssrLoadModule('/src/shared/hooks/useAsyncLoad.tsx'));
  ({ DesignSystemProvider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => {
  await server?.close();
});
const render = (Component, props) =>
  renderToStaticMarkup(createElement(DesignSystemProvider, null, createElement(Component, props)));

test('leader reuses the portal header while preserving assignee/admin menu policies', () => {
  const common = {
    userName: '예시 사용자',
    menuItems: [{ key: 'members', label: '팀 구성원' }],
    activeSection: 'organization',
  };
  const leader = render(WorkspaceLayout, { ...common, leader: true });
  assert.ok(leader.includes('권한 관리'));
  assert.ok(leader.includes('예시 사용자 프로필 메뉴'));
  assert.ok(leader.includes('aria-label="알림함"'));
  assert.ok(leader.includes('>사용자</span>'));
  assert.ok(!leader.includes('class="workspace-sidebar'));
  const assignee = render(WorkspaceLayout, { ...common, assignee: true });
  assert.ok(!assignee.includes('>사용자</span>'));
  const admin = render(WorkspaceLayout, common);
  assert.ok(admin.includes('class="workspace-sidebar'));
  assert.ok(admin.includes('LION TIME System'));
});

test('leader loading hides record and mutation controls; API mode never claims example data', () => {
  const html = render(LeaderWorkspace, {
    source: { mode: 'api' },
    view: 'review',
    userName: '예시 리더',
    scope: '범위',
    onNavigate() {},
  });
  assert.ok(html.includes('불러오는 중입니다.'));
  assert.ok(!html.includes('예시 데이터 · 서버에 저장되지 않습니다.'));
  assert.ok(!html.includes('제출 상세 보기'));
  assert.ok(!html.includes('제출 메모 검토'));
  assert.ok(!html.includes('ant-drawer-body'));
});

test('leader fetch failures expose retry and never render an empty-success state', () => {
  const html = render(AsyncLoadState, { loading: false, error: '목록을 조회할 수 없습니다.', retry() {} });
  assert.ok(html.includes('role="alert"'));
  assert.ok(html.includes('목록을 조회할 수 없습니다.'));
  assert.ok(html.includes('다시 시도'));
  assert.ok(!html.includes('결과가 없습니다'));
});
