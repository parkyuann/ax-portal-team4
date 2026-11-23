import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, View, Home, Provider;
before(async () => {
  globalThis.location = new URL('http://localhost/workspace?view=statistics');
  globalThis.sessionStorage = { getItem: () => null };
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ QuestionStatisticsPreview: View } = await server.ssrLoadModule('/src/dev/QuestionStatisticsPreview.tsx'));
  ({ AdminHomePreview: Home } = await server.ssrLoadModule('/src/dev/AdminHomePreview.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); delete globalThis.location; delete globalThis.sessionStorage; });
const render = (Component, businessId = 'business-1') => renderToStaticMarkup(createElement(Provider, null, createElement(Component, { businessId, onNavigate() {} })));
test('W27 카드·필터·표·차트·분모와 사업 빈 상태', () => {
  const html=render(View);
  for(const label of ['통계 시작일','통계 종료일','통계 조직','통계 영역','통계 분류','집계 질문','TOP 10 질문 의도','답 없음 유형','주별 질문','KST']) assert.ok(html.includes(label),label);
  assert.ok(render(View,'business-2').includes('집계할 질문 통계가 없습니다.'));
  assert.ok(render(Home).includes('AI 질문 통계'));
  assert.ok(!html.includes('question-0'));
});
test('W27 로딩·오류·빈 상태와 재시도', () => {
  for(const state of ['loading','error','empty']) {
    globalThis.location=new URL('http://localhost/workspace?statisticsState='+state);
    const html=render(View);
    assert.ok(!html.includes('TOP 10 질문 의도'));
    if(state==='empty') assert.ok(html.includes('집계할 질문 통계가 없습니다.'));
    if(state==='error') assert.ok(html.includes('다시'));
  }
});
