import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { readFileSync } from 'node:fs';

let server, Workspace, Provider;
before(async () => {
  globalThis.location = new URL('http://localhost/workspace?view=csv-import');
  globalThis.sessionStorage = { getItem: () => null };
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ default: Workspace } = await server.ssrLoadModule('/src/features/workspace/WorkspacePage.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); delete globalThis.location; delete globalThis.sessionStorage; });
function render(view) {
  globalThis.location = new URL('http://localhost/workspace?view=' + view);
  return renderToStaticMarkup(createElement(Provider, null, createElement(Workspace)));
}
test('W14 직접 진입은 과정 관리 선택, 양식, 초기 빈 상태와 비활성 승인을 렌더링한다', () => {
  const html = render('csv-import');
  assert.match(html, /CSV 일괄 가져오기 · Dry Run/);
  assert.match(html, /CSV 양식 다운로드/);
  assert.match(html, /파일 선택 후 Dry Run을 실행해 주세요/);
  assert.match(html, /aria-current="page"[^>]*><img[^>]*><span>과정/);
  assert.match(html, /disabled=""[^>]*><span>최종 적용 승인/);
  assert.doesNotMatch(html, /홈 \/ 관리자 \/ undefined/);
});
test('관리자 홈은 과정 목록으로, 과정 목록은 CSV 가져오기로 연결한다', () => {
  const home = render('admin');
  const courses = render('courses');
  assert.match(home, /<button(?![^>]*disabled)[^>]*>.*?과정 · 담당자 배정/);
  assert.match(courses, /<button(?![^>]*disabled)[^>]*><span>CSV 일괄 가져오기/);
  const homeSource = readFileSync(new URL('../src/dev/AdminHomePreview.tsx', import.meta.url), 'utf8');
  const workspaceSource = readFileSync(new URL('../src/features/workspace/WorkspacePage.tsx', import.meta.url), 'utf8');
  assert.match(homeSource, /menu: 'courses'/);
  assert.doesNotMatch(home, /<span>CSV Dry Run/);
  assert.match(workspaceSource, /changeMenu\('csv-import'\)/);
});
