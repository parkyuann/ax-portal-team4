import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, Panel, Layout, Provider, submit, parseSavedPosition, clampPosition, shouldOpenChatAbove;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AiChatPanel: Panel, submitPreviewQuestion: submit, shouldOpenChatAbove } = await server.ssrLoadModule('/src/shared/ai-chat/AiChatPanel.tsx'));
  ({ parseSavedPosition, clampPosition } = await server.ssrLoadModule('/src/shared/layout/AiChatLauncher.tsx'));
  ({ WorkspaceLayout: Layout } = await server.ssrLoadModule('/src/shared/layout/WorkspaceLayout.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); });
test('AI 초기 화면은 서버 계약과 동일한 1000자 제한과 미연결 안내를 제공한다', () => {
  const html = renderToStaticMarkup(createElement(Provider, null, createElement(Panel, { onClose() {} })));
  assert.match(html, /maxLength="1000"/i);
  assert.match(html, /0.*1000/);
  assert.match(html, /AI 답변 연결 준비 중/);
  assert.doesNotMatch(html, /회의실|휴가|택배|업무 기록 요약/);
});
test('공통 스킵 링크는 실제 본문 대상으로 연결된다', () => {
  const html = renderToStaticMarkup(createElement(Provider, null, createElement(Layout)));
  assert.match(html, /href="#workspace-content"/);
  assert.match(html, /id="workspace-content"/);
});

test('미연결 전송은 네트워크 요청 없이 안내한다', () => { const old=globalThis.fetch; let calls=0,notice=''; globalThis.fetch=()=>{calls++;throw Error('요청 금지');}; try { submit({preventDefault(){}},'질문 예시',text=>notice=text); assert.equal(calls,0);assert.match(notice,/전송되거나 저장되지/); } finally {globalThis.fetch=old;} });
test('저장된 AI 버튼 위치는 16px 이상의 유한한 숫자만 사용한다', () => {
  for (const value of [null, '', 'abc', 'Infinity', '15.9']) {
    assert.equal(parseSavedPosition(value), null);
  }
  assert.equal(parseSavedPosition('16'), 16);
  assert.equal(parseSavedPosition('120.5'), 120.5);
});

test('AI 버튼 위치는 반올림하고 화면 상하 경계를 적용한다', () => {
  assert.equal(clampPosition(-10, 800), 16);
  assert.equal(clampPosition(120.6, 800), 121);
  assert.equal(clampPosition(900, 800), 714);
  assert.equal(clampPosition(100, 90), 16);
});

test('위쪽이 320px 이상이거나 아래쪽 이상이면 채팅을 위에 표시한다', () => {
  assert.equal(shouldOpenChatAbove(320, 500), true);
  assert.equal(shouldOpenChatAbove(319, 500), false);
  assert.equal(shouldOpenChatAbove(200, 199), true);
  assert.equal(shouldOpenChatAbove(200, 200), true);
});
