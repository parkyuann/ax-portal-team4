import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server;
let StatusTag;
let FeedbackState;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ StatusTag } = await server.ssrLoadModule('/src/shared/design-system/StatusTag.tsx'));
  ({ FeedbackState } = await server.ssrLoadModule('/src/shared/design-system/FeedbackState.tsx'));
});
after(async () => {
  await server?.close();
});
test('상태는 색상과 함께 텍스트를 표시하고 잘못된 의미값은 거부한다', () => {
  const html = renderToStaticMarkup(createElement(StatusTag, { tone: 'warning' }, '마감 임박'));
  assert.ok(html.includes('마감 임박'));
  assert.throws(() => renderToStaticMarkup(createElement(StatusTag, { tone: 'invalid' }, '상태')), /지원하지 않는/);
});
test('로딩·오류는 보조 기술로 알리고 오류 재시도 동작을 제공한다', () => {
  const loading = renderToStaticMarkup(createElement(FeedbackState, { state: 'loading' }));
  assert.ok(loading.includes('role="status"'));
  const error = renderToStaticMarkup(createElement(FeedbackState, { state: 'error', onRetry() {} }));
  assert.ok(error.includes('role="alert"'));
  assert.ok(error.includes('다시 시도'));
});
