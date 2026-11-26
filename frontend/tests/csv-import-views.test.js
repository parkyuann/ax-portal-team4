import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { prerenderToNodeStream } from 'react-dom/static';
import { text } from 'node:stream/consumers';
import { readFileSync } from 'node:fs';

// 관리자 세션 응답 예시. 화면 진입은 서버 세션이 있을 때만 일어난다.
const session = {
  availableBusinesses: [{ id: 'business-1', name: '사업 1' }],
  activeBusinessId: 'business-1',
  activeRoleAssignmentId: 'role-admin',
  permissions: [],
  user: {
    id: 'admin-1',
    name: '예시 관리자',
    email: 'admin@example.com',
    status: 'ACTIVE',
    roles: [{ id: 'role-admin', role: 'ADMIN', scopeType: 'GLOBAL', scopeId: null, businessId: 'business-1' }],
  },
  application: null,
};

let server, Workspace, Provider;
before(async () => {
  globalThis.location = new URL('http://localhost/workspace?view=csv-import');
  globalThis.sessionStorage = { getItem: () => null };
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ default: Workspace } = await server.ssrLoadModule('/src/features/workspace/WorkspacePage.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule(
    '/src/shared/design-system/DesignSystemProvider.tsx',
  ));
});
after(async () => {
  await server?.close();
  delete globalThis.location;
  delete globalThis.sessionStorage;
});
// 관리자 화면은 지연 로딩되므로 Suspense가 끝난 뒤의 HTML을 비교한다.
async function render(view) {
  globalThis.location = new URL('http://localhost/workspace?view=' + view);
  const { prelude } = await prerenderToNodeStream(createElement(Provider, null, createElement(Workspace, { session })));
  return text(prelude);
}
test('W14 직접 진입은 과정 관리 선택, 양식과 초기 업로드 상태를 렌더링한다', async () => {
  const html = await render('csv-import');
  assert.match(html, /CSV로 일괄 가져오기/);
  assert.match(html, /CSV 양식 다운로드/);
  assert.match(html, /CSV 파일을 업로드하면 검증 결과를 표시합니다/);
  assert.match(html, /aria-current="page"[^>]*><img[^>]*><span>과정/);
  assert.doesNotMatch(html, /과정 적용하기/);
  assert.doesNotMatch(html, /홈 \/ 관리자 \/ undefined/);
});
test('관리자 홈은 과정 목록으로, 과정 목록은 CSV 가져오기로 연결한다', async () => {
  const home = await render('admin');
  const courses = await render('courses');
  assert.match(home, /<button(?![^>]*disabled)[^>]*>.*?과정 · 담당자 배정/);
  assert.match(courses, /<button(?![^>]*disabled)[^>]*><img[^>]*>CSV로 가져오기/);
  const homeSource = readFileSync(new URL('../src/features/admin/home/AdminHome.tsx', import.meta.url), 'utf8');
  const adminSource = readFileSync(new URL('../src/features/admin/AdminScreen.tsx', import.meta.url), 'utf8');
  assert.match(homeSource, /menu: 'courses'/);
  assert.doesNotMatch(home, /<span>CSV Dry Run/);
  assert.match(adminSource, /onImport=\{\(\) => onNavigate\('csv-import'\)\}/);
});
