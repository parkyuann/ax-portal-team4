import test from 'node:test';
import assert from 'node:assert/strict';
import { act, createElement, Suspense } from 'react';
import { JSDOM } from 'jsdom';
import { createServer } from 'vite';

// 지연 로딩 화면의 청크 로드 실패 화면과 메뉴 이동 시 복구를 실제 렌더로 확인한다.
test('청크를 받지 못하면 새로고침 안내를 표시하고, 다른 메뉴로 이동하면 오류 상태를 지운다', async (t) => {
  const { window } = new JSDOM('<div id="root"></div>', { url: 'http://localhost/workspace' });
  const browserGlobals = {
    window,
    document: window.document,
    getComputedStyle: window.getComputedStyle.bind(window),
    matchMedia: () => ({ matches: false, addEventListener() {}, removeEventListener() {} }),
    IS_REACT_ACT_ENVIRONMENT: true,
  };
  const previousGlobals = Object.getOwnPropertyDescriptors(globalThis);
  Object.assign(globalThis, browserGlobals);
  t.mock.method(console, 'error', () => {});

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

  const { createRoot } = await import('react-dom/client');
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  const { lazyNamed, ScreenErrorBoundary, ScreenLoading } = await server.ssrLoadModule(
    '/src/shared/lazy/lazyScreen.tsx',
  );
  // sessionStorage가 없는 환경이므로 자동 새로고침 없이 바로 오류 화면으로 간다.
  const Broken = lazyNamed(
    () => Promise.reject(new TypeError('Failed to fetch dynamically imported module')),
    'Broken',
  );
  const Working = () => createElement('p', null, '정상 화면');
  const view = (resetKey, child) =>
    createElement(
      ScreenErrorBoundary,
      { resetKey },
      createElement(Suspense, { fallback: createElement(ScreenLoading) }, child),
    );

  const container = window.document.getElementById('root');
  root = createRoot(container);
  await act(async () => root.render(view('users', createElement(Broken))));
  await act(async () => {});
  assert.match(container.textContent, /화면을 불러오지 못했습니다/);
  assert.match(container.textContent, /새로고침해 주세요/);
  assert.ok(container.querySelector('[role="alert"] button'), '새로고침 버튼을 표시한다');

  await act(async () => root.render(view('courses', createElement(Working))));
  assert.match(container.textContent, /정상 화면/);
  assert.doesNotMatch(container.textContent, /불러오지 못했습니다/);
});
