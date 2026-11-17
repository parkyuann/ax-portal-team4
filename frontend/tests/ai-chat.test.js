import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, Panel, Layout, Provider, submit;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AiChatPanel: Panel, submitPreviewQuestion: submit } = await server.ssrLoadModule('/src/shared/ai-chat/AiChatPanel.tsx'));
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