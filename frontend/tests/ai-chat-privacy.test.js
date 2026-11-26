import test from 'node:test';
import assert from 'node:assert/strict';
import { act, createElement } from 'react';
import { JSDOM } from 'jsdom';
import { createServer } from 'vite';

test('ASK01 개인정보 차단 시 경고를 표시하고 질문 원문을 화면과 대화 이력에 남기지 않는다', async (t) => {
  const { window } = new JSDOM('<div id="chat-root"></div>', { url: 'http://localhost/' });
  const { document } = window;
  const browserGlobals = {
    window,
    document,
    localStorage: window.localStorage,
    getComputedStyle: window.getComputedStyle.bind(window),
    matchMedia: () => ({ matches: false, addEventListener() {}, removeEventListener() {} }),
    addEventListener: window.addEventListener.bind(window),
    removeEventListener: window.removeEventListener.bind(window),
    IS_REACT_ACT_ENVIRONMENT: true,
  };
  const previousGlobals = Object.getOwnPropertyDescriptors(globalThis);
  Object.assign(globalThis, browserGlobals);
  window.HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  window.HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  window.HTMLElement.prototype.scrollTo = () => {};

  let root, server;
  t.after(async () => {
    try {
      if (root) await act(() => root.unmount());
    } finally {
      for (const key of Object.keys(browserGlobals)) {
        if (previousGlobals[key]) Object.defineProperty(globalThis, key, previousGlobals[key]);
        else delete globalThis[key];
      }
      window.close();
      await server?.close();
    }
  });

  const blockedQuestion = '합성 개인정보 차단 테스트 질문';
  const askRequests = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test' });
    askRequests.push([url, options.method, JSON.parse(options.body)]);
    return Response.json({ error: { code: 'PERSONAL_DATA_DETECTED' } }, { status: 422 });
  });
  const { createRoot } = await import('react-dom/client');
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  const { authApi } = await server.ssrLoadModule('/src/features/auth/authApi.ts');
  const { AiChatPanel } = await server.ssrLoadModule('/src/shared/ai-chat/AiChatPanel.tsx');
  const { DesignSystemProvider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx');
  await authApi.config();
  const container = document.getElementById('chat-root');
  const history = { current: [] };
  root = createRoot(container);
  await act(() =>
    root.render(
      createElement(DesignSystemProvider, null, createElement(AiChatPanel, { businessId: '1', history, onClose() {} })),
    ),
  );

  const input = container.querySelector('textarea');
  const send = container.querySelector('button[aria-label="질문 보내기"]');
  await act(() => {
    const { set } = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');
    set.call(input, blockedQuestion);
    input.dispatchEvent(new window.Event('input', { bubbles: true }));
  });
  assert.equal(send.disabled, false);
  await act(() => send.click());

  assert.deepEqual(askRequests, [['/api/ask', 'POST', { businessId: '1', question: blockedQuestion }]]);
  assert.match(container.textContent, /개인정보 감지 · 답변 차단/);
  assert.match(container.textContent, /개인정보를 지우고 다시 물어보세요/);
  assert.equal(input.value, '');
  assert.equal(container.textContent.includes(blockedQuestion), false);
  assert.deepEqual(history.current, []);

  await act(() => container.querySelector('button[aria-label="이전 대화"]').click());
  const historyMenu = container.querySelector('section[aria-label="이전 대화"]');
  assert.match(historyMenu.textContent, /이전 대화가 없습니다/);
  assert.equal(historyMenu.textContent.includes(blockedQuestion), false);
});
