import test from 'node:test';
import assert from 'node:assert/strict';
import { act, createElement } from 'react';
import { JSDOM } from 'jsdom';
import { createServer } from 'vite';

test('질문 통계는 F34 API 응답으로 요약 카드·TOP 10 의도·답 없음 질문을 표시한다', async (t) => {
  const { window } = new JSDOM('<div id="root"></div>', { url: 'http://localhost/' });
  const browserGlobals = {
    window,
    document: window.document,
    // antd가 참조하는 DOM 생성자(HTMLElement·SVGElement 등)를 jsdom에서 가져온다.
    ...Object.fromEntries(
      Object.getOwnPropertyNames(window)
        .filter((key) => /^(HTML|SVG)?(Element|Node)$|^(HTML|SVG)\w*Element$/.test(key))
        .map((key) => [key, window[key]]),
    ),
    localStorage: window.localStorage,
    getComputedStyle: window.getComputedStyle.bind(window),
    matchMedia: () => ({ matches: false, addEventListener() {}, removeEventListener() {} }),
    addEventListener: window.addEventListener.bind(window),
    removeEventListener: window.removeEventListener.bind(window),
    ResizeObserver: class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
    IS_REACT_ACT_ENVIRONMENT: true,
  };
  const previousGlobals = Object.getOwnPropertyDescriptors(globalThis);
  Object.assign(globalThis, browserGlobals);
  window.matchMedia = browserGlobals.matchMedia;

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

  const requests = [];
  t.mock.method(globalThis, 'fetch', async (url) => {
    requests.push(url);
    return Response.json({
      questions: 40,
      unanswered: 10,
      candidatesShown: 8,
      candidatesSelected: 2,
      frequentIntents: [
        { intentId: '1', name: '의도 1', questions: 12 },
        { intentId: '2', name: '의도 2', questions: 4 },
      ],
      frequentUnanswered: [{ question: '합성 답 없음 질문', questions: 6 }],
    });
  });
  const { createRoot } = await import('react-dom/client');
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  const { QuestionStatistics } = await server.ssrLoadModule('/src/features/knowledge/QuestionStatistics.tsx');
  const { DesignSystemProvider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx');

  root = createRoot(window.document.getElementById('root'));
  await act(() =>
    root.render(createElement(DesignSystemProvider, null, createElement(QuestionStatistics, { businessId: '7' }))),
  );
  await act(() => new Promise((resolve) => setTimeout(resolve, 0)));

  assert.deepEqual(requests, ['/api/admin/question-statistics?businessId=7']);
  const text = window.document.body.textContent;
  for (const expected of [
    '집계 질문40전체 기간',
    '응답 있음3075.0%',
    '답 없음1025.0%',
    '후보 선택률25.0%2 / 8건',
    '1의도 11230.0%',
    '2의도 2410.0%',
    '합성 답 없음 질문6건',
  ])
    assert.ok(text.includes(expected), expected);
});
