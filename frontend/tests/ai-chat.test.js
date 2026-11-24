import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, Panel, Layout, Provider, chatApi, authApi, presentAnswer, citationHref, selectedTurn, resolveChatScreen, mockConfig, parseSavedPosition, clampPosition, shouldOpenChatAbove;
before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  ({ AiChatPanel: Panel, shouldOpenChatAbove } = await server.ssrLoadModule('/src/shared/ai-chat/AiChatPanel.tsx'));
  ({ chatApi, presentAnswer, citationHref, selectedTurn } = await server.ssrLoadModule('/src/shared/ai-chat/chatApi.ts'));
  ({ authApi } = await server.ssrLoadModule('/src/features/auth/authApi.ts'));
  ({ resolveChatScreen } = await server.ssrLoadModule('/src/features/workspace/WorkspacePage.tsx'));
  mockConfig = await server.ssrLoadModule('/src/mocks/config.ts');
  ({ parseSavedPosition, clampPosition } = await server.ssrLoadModule('/src/shared/layout/AiChatLauncher.tsx'));
  ({ WorkspaceLayout: Layout } = await server.ssrLoadModule('/src/shared/layout/WorkspaceLayout.tsx'));
  ({ DesignSystemProvider: Provider } = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); });
test('AI 초기 화면은 서버 계약과 동일한 1000자 제한과 로그인 안내를 제공한다', () => {
  const html = renderToStaticMarkup(createElement(Provider, null, createElement(Panel, { onClose() {} })));
  assert.match(html, /maxLength="1000"/i);
  assert.match(html, /0.*1000/);
  assert.match(html, /로그인 후 AI 질문/);
  assert.doesNotMatch(html, /aria-label="예시 질문"/);
});
test('개발 MSW 초기화 후에만 예시 질문이 표시된다', () => {
  mockConfig.markMockAssigneeReady();
  const html = renderToStaticMarkup(createElement(Provider, null, createElement(Panel, { onClose() {} })));
  assert.match(html, /aria-label="예시 질문"/);
  assert.match(html, /문서 화면은 어디에 있나요/);
  assert.doesNotMatch(html, /비품 신청은 어디서 해요/);
});
test('공통 스킵 링크는 실제 본문 대상으로 연결된다', () => {
  const html = renderToStaticMarkup(createElement(Provider, null, createElement(Layout)));
  assert.match(html, /href="#workspace-content"/);
  assert.match(html, /id="workspace-content"/);
});

test('실제 계약의 응답 유형에 따라 표시할 필드를 고른다', () => {
  const source = { documentId: '1', title: '가이드.pdf', page: 2, excerpt: '관련 규정' };
  const base = { logId: '10', citations: [source], candidates: [], screenPath: null, answer: null };
  assert.equal(presentAnswer({ ...base, resultType: 'ANSWER', answer: { text: ' 답변 ' } }).text, '답변');
  assert.deepEqual(presentAnswer({ ...base, resultType: 'DOCUMENTS' }).citations, [source]);
  assert.equal(presentAnswer({ ...base, resultType: 'DOCUMENTS', citations: [] }).text, '');
  assert.equal(presentAnswer({ ...base, resultType: 'SCREEN', screenPath: '/tasks' }).screenPath, '/tasks');
  assert.equal(presentAnswer({ ...base, resultType: 'SCREEN', screenPath: '/templates' }).screenPath, '/templates');
  assert.equal(presentAnswer({ ...base, resultType: 'SCREEN', screenPath: '//other.test/tasks' }).screenPath, '');
  assert.equal(presentAnswer({ ...base, resultType: 'SCREEN', screenPath: '/\\other.test/tasks' }).screenPath, '');
  assert.deepEqual(presentAnswer({ ...base, resultType: 'NO_ANSWER' }).citations, []);
});

test('선택 후 받은 후보나 조건별 Q&A는 이어서 선택하고 최종 답변에서만 선택을 마친다', () => {
  const base = { logId: '10', resultType: 'CANDIDATES', intentId: '1' };
  const followup = presentAnswer({ ...base, candidates: [{ intentId: '2', name: '후보 2', score: 0.7 }] });
  assert.equal(selectedTurn('질문', followup).handled, undefined);
  const qaChoices = [{ qaId: '20', question: '조건 1' }, { qaId: '21', question: '조건 2' }];
  const choices = presentAnswer({ ...base, qaChoices });
  assert.deepEqual(choices.qaChoices, qaChoices);
  assert.equal(choices.intentId, '1');
  assert.equal(choices.logId, '10');
  assert.equal(selectedTurn('질문', choices).handled, undefined);
  const answer = presentAnswer({ ...base, resultType: 'ANSWER', answer: { text: '최종 답변' } });
  assert.equal(selectedTurn('질문', answer).handled, 'selected');
});

test('ASK02는 같은 로그에 의도와 조건별 Q&A를 차례로 전송한다', async t => {
  const base = { logId: '10', intentId: '1' };
  const requests = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.endsWith('/auth/config')) return Response.json({ mode: 'DEMO', csrfToken: 'test' });
    assert.match(url, /\/api\/ask\/10\/selection$/);
    assert.equal(options.method, 'POST');
    const body = JSON.parse(options.body);
    requests.push(body);
    return Response.json(body.qaId
      ? { ...base, resultType: 'ANSWER', answer: { text: '최종 답변' } }
      : { ...base, resultType: 'CANDIDATES', qaChoices: [{ qaId: '20', question: '조건 1' }] });
  });
  await authApi.config();
  const signal = new AbortController().signal;
  const options = await chatApi.select('10', { intentId: '1' }, signal);
  const result = await chatApi.select(options.logId, { intentId: options.intentId, qaId: options.qaChoices[0].qaId }, signal);
  assert.deepEqual(requests, [{ intentId: '1' }, { intentId: '1', qaId: '20' }]);
  assert.equal(result.text, '최종 답변');
});

test('출처는 인용한 파일 세대와 페이지로만 열고 같은 판의 중복만 제거한다', () => {
  const source = { documentId: '1', title: '가이드.pdf', page: 2, excerpt: '관련 규정' };
  const pinned = { ...source, fileVersion: 3, fileUrl: '/api/documents/1/file?fileVersion=3#page=2' };
  assert.match(citationHref(pinned), /\/api\/documents\/1\/file\?fileVersion=3#page=2$/);
  assert.equal(citationHref({ ...source, fileVersion: 3 }), citationHref(pinned));
  assert.equal(citationHref({ ...source, fileUrl: pinned.fileUrl }), citationHref(pinned));
  assert.equal(citationHref(source), undefined);
  assert.equal(citationHref({ ...pinned, fileVersion: 4 }), undefined);
  assert.equal(citationHref({ ...pinned, fileUrl: '//other.test' + pinned.fileUrl }), undefined);
  assert.equal(citationHref({ ...source, fileUrl: '/api/documents/2/file?fileVersion=3#page=2' }), undefined);
  const citations = [pinned, pinned, { ...source, fileVersion: 4 }];
  assert.equal(presentAnswer({ resultType: 'DOCUMENTS', citations }).citations.length, 2);
});

test('업무 화면 경로는 실제 역할 메뉴로 이동하고 없는 메뉴는 알려준다', () => {
  assert.equal(resolveChatScreen('admin', '/templates'), 'templates');
  assert.equal(resolveChatScreen('assignee', '/my-tasks'), 'tasks');
  assert.equal(resolveChatScreen('leader', '/tasks'), 'review');
  assert.equal(resolveChatScreen('admin', '/documents'), 'guidelines');
  assert.equal(resolveChatScreen('assignee', '/templates'), undefined);
  assert.equal(resolveChatScreen('admin', '/missing'), undefined);
});

test('후보는 확신도 순으로 중복을 제거해 최대 세 개 표시한다', () => {
  const candidates = [
    { intentId: '4', name: '넷째', score: 0.3 },
    { intentId: '2', name: '둘째', score: 0.5 },
    { intentId: '1', name: '첫째', score: 0.6 },
    { intentId: '1', name: '중복', score: 0.45 },
    { intentId: '3', name: '셋째', score: 0.4 },
  ];
  assert.deepEqual(presentAnswer({ resultType: 'CANDIDATES', candidates }).candidates.map(item => item.intentId), ['1', '2', '3']);
});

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
