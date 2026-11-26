import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, View, Home, Provider;
before(async () => {
  globalThis.location = new URL('http://localhost/workspace?view=compliance');
  globalThis.sessionStorage = { getItem: () => null };
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ ComplianceReport: View } = await server.ssrLoadModule('/src/features/admin/reports/ComplianceReport.tsx'));
  ({ AdminHome: Home } = await server.ssrLoadModule('/src/features/admin/home/AdminHome.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); delete globalThis.location; delete globalThis.sessionStorage; });
const render = (Component, businessId = 'business-1') => renderToStaticMarkup(createElement(Provider, null, createElement(Component, { businessId, onNavigate() {} })));
test('W25 정상 상태의 필터·집계·CSV·상세와 사업 범위', () => {
  const html = render(View);
  for (const label of ['이행 현황 리포트', 'CSV 다운로드', '마감 시작일', '마감 종료일', '담당자', '조회하기', '진행률', '미완료 업무 상세', '기한 경과']) assert.ok(html.includes(label), label);
  assert.ok(render(View, 'business-2').includes('집계할 업무 데이터가 없습니다.'));
  assert.ok(render(Home).includes('이행 현황 리포트'));
});
test('W25 로딩·오류·빈 상태 및 저장소 오류', () => {
  for (const state of ['loading', 'error', 'empty']) {
    globalThis.location = new URL('http://localhost/workspace?listState=' + state);
    const html = render(View);
    assert.ok(!html.includes('미완료 업무 상세'));
    if (state === 'empty') assert.ok(html.includes('집계할 업무 데이터가 없습니다.'));
  }
  globalThis.location = new URL('http://localhost/workspace');
  globalThis.sessionStorage = { getItem: () => '{broken' };
  assert.ok(render(View).includes('저장된 과정 데이터를 읽지 못했습니다.'));
});
