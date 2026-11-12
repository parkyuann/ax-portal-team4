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
test('W27 카드·필터·표·차트·분모·후속 연결 대기와 사업 빈 상태', () => {
  const html=render(View);
  for(const label of ['F34 권장','통계 시작일','통계 종료일','통계 조직','통계 영역','통계 분류','집계 질문','후보 선택률','TOP10','답 없음 유형','주별 질문','KST','고유 질문','서버 공식 정의는 미확정','연결 대기']) assert.ok(html.includes(label),label);
  assert.ok(render(View,'business-2').includes('집계할 질문 통계가 없습니다.'));
  assert.ok(render(Home).includes('AI 질문 통계'));
  assert.ok(!html.includes('question-0'));
});
test('W27 로딩·오류·빈 상태와 재시도', () => {
  for(const state of ['loading','error','empty']) {
    globalThis.location=new URL('http://localhost/workspace?statisticsState='+state);
    const html=render(View);
    assert.ok(!html.includes('자주 묻는 의도 TOP10'));
    if(state==='empty') assert.ok(html.includes('산출 불가 (분모 0건)'));
    if(state==='error') assert.ok(html.includes('다시'));
  }
});
