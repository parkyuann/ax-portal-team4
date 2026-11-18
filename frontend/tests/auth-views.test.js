import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { previewContext } from '../src/features/auth/preview.ts';

let server;
let ApprovalPage;
let LoginPage;
let ViewerWorkspacePage;
let Provider;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ ApprovalPage } = await server.ssrLoadModule('/src/features/auth/ApprovalPage.tsx'));
  ({ LoginPage } = await server.ssrLoadModule('/src/features/auth/LoginPage.tsx'));
  ({ ViewerWorkspacePage } = await server.ssrLoadModule('/src/features/workspace/ViewerWorkspacePage.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); });

test('열람 전용 업무 화면은 관리자 메뉴와 변경 동작을 제공하지 않는다', () => {
  const originalLocation = globalThis.location;
  globalThis.location = new URL('http://localhost/workspace');
  try {
    const context = { ...previewContext('active'), user: { ...previewContext('active').user, roles: [{ id: 'viewer', role: 'VIEWER', scopeType: 'ORG_UNIT', scopeId: '1', businessId: 'preview-business' }] }, activeRoleAssignmentId: 'viewer' };
    const html = renderToStaticMarkup(createElement(Provider, null, createElement(ViewerWorkspacePage, { context, busy: false, onContextChange() {}, onLogout() {} })));
    assert.match(html, /열람 전용/);
    assert.match(html, /예시 업무 1/);
    assert.match(html, /프로필 메뉴/);
    assert.doesNotMatch(html, /완료 및 메모 제출|완료 취소|과정 등록|가입 승인 대기|시스템 관리/);
  } finally {
    if (originalLocation === undefined) delete globalThis.location;
    else globalThis.location = originalLocation;
  }
});

test('W02는 대기·거절 내용을 동시에 렌더링하지 않는다', () => {
  const render = (state) => {
    const context = previewContext(state);
    return renderToStaticMarkup(createElement(ApprovalPage, { context, application: context.application, preview: true }));
  };
  const pending = render('pending');
  assert.ok(pending.includes('조직의 승인을 기다리고 있어요'));
  assert.ok(!pending.includes('가입 신청이 승인되지 않았어요'));
  const rejected = render('rejected');
  assert.ok(rejected.includes('가입 신청이 승인되지 않았어요'));
  assert.ok(!rejected.includes('조직의 승인을 기다리고 있어요'));
});

test('데모 로그인 폼은 이메일·이름과 Google 로그인 안내를 표시하고 비밀번호는 받지 않는다', () => {
  const html = renderToStaticMarkup(createElement(LoginPage));
  assert.ok(html.includes('메일 주소'));
  assert.ok(html.includes('이름'));
  assert.ok(!html.includes('>회원가입<'));
  assert.ok(html.includes('Google'));
  assert.ok(html.includes('데모 버전에서는 이메일과 이름'));
  assert.ok(html.includes('반갑습니다'));
  assert.ok(!html.includes('type="password"'));
  assert.ok(!html.includes('시험 로그인'));
  assert.ok(!html.includes('disabled=""'));
});

test('개발용 승인 완료 미리보기는 완료 상태를 표시한다', () => {
  const context = previewContext('active');
  const html = renderToStaticMarkup(createElement(ApprovalPage, { context, application: null, preview: true }));
  assert.ok(html.includes('가입 승인이 완료되었어요'));
  assert.ok(!html.includes('조직의 승인을 기다리고 있어요'));
});
