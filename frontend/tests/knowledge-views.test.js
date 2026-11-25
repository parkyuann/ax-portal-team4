import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';

let server, Layout, Logs, Knowledge, Statistics, Provider;
before(async () => {
  globalThis.location = new URL('http://localhost/workspace?view=question-logs');
  globalThis.sessionStorage = { getItem: () => null };
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AdminChatbotLayout: Layout } = await server.ssrLoadModule('/src/dev/AdminChatbotLayout.tsx'));
  ({ AdminQuestionLogs: Logs } = await server.ssrLoadModule('/src/features/knowledge/AdminQuestionLogs.tsx'));
  ({ AdminKnowledge: Knowledge } = await server.ssrLoadModule('/src/features/knowledge/AdminKnowledge.tsx'));
  ({ QuestionStatisticsPreview: Statistics } = await server.ssrLoadModule('/src/dev/QuestionStatisticsPreview.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); delete globalThis.location; delete globalThis.sessionStorage; });
const render = (Component, props) => renderToStaticMarkup(createElement(Provider, null, createElement(Component, props)));

test('챗봇 관리 메뉴와 첫 화면에 답 없음 질문 처리·지식 관리가 있다', () => {
  const landing = render(Layout, { active: 'chatbot', onNavigate() {} });
  for (const label of ['질문 통계', '답 없음 질문 처리', '지식 관리', '가이드라인 문서 목록']) assert.ok(landing.includes(label), label);
  const nav = render(Layout, { active: 'knowledge', onNavigate() {} });
  assert.match(nav, /aria-current="page"[^>]*>(?:(?!<\/button>).)*지식 관리/s);
});

test('답 없음 질문 처리는 필터와 개인정보 안내를 두고 첫 조회 중 상태를 표시한다', () => {
  const html = render(Logs, { businessId: '10', onNavigate() {} });
  for (const label of ['답 없음 질문 처리', '답 없음만', '전체 질문', '처리 상태', '원문은 표시되지 않습니다', '불러오는 중입니다.']) assert.ok(html.includes(label), label);
});

test('지식 관리는 의도·Q&A 탭과 등록 버튼을 표시한다', () => {
  const html = render(Knowledge, { businessId: '10', onNavigate() {} });
  for (const label of ['지식 관리', '의도 · 예시 질문', '등록 Q&amp;A', '+ 의도 등록', '의도 검색']) assert.ok(html.includes(label), label);
});

test('실데이터 통계는 예시 표시와 조직·영역 필터를 숨긴다', () => {
  const html = render(Statistics, { businessId: '10', live: true });
  assert.ok(!html.includes('화면 확인용 예시 데이터'));
  assert.ok(!html.includes('통계 조직') && !html.includes('통계 영역'));
  assert.ok(html.includes('통계 분류'));
  assert.ok(html.includes('조직·영역별 집계는 제공하지 않습니다'));
});
