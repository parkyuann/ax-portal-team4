import test from 'node:test';
import assert from 'node:assert/strict';
import { allPages, knowledgeApi, knowledgeErrorMessage } from '../src/features/knowledge/knowledgeApi.ts';
import { authApi, clearCsrfToken, ApiError } from '../src/features/auth/authApi.ts';
import { frequentNoAnswerQuestions, toQuestionStat } from '../src/features/knowledge/questionLogStats.ts';
import { questionCounts } from '../src/dev/questionStatistics.ts';
import { formatKst } from '../src/features/knowledge/knowledgeUi.ts';

const log = (overrides = {}) => ({
  id: '1', businessId: '10', question: '연차 어디서 신청해요?', resultType: 'NO_ANSWER', intentId: null, noAnswer: true,
  selectedIntentId: null, status: 'OPEN', resolution: null, linkedIntentId: null, createdAt: '2026-11-24T01:00:00Z', version: 0, ...overrides,
});

test('NLP10 질문 로그 조회는 사업·답 없음·상태·페이지를 쿼리로 보낸다', async (t) => {
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    const url = new URL(path, 'http://localhost');
    assert.equal(url.pathname, '/api/admin/question-logs');
    assert.deepEqual(Object.fromEntries(url.searchParams), { businessId: '10', noAnswer: 'true', status: 'OPEN', page: '2', size: '20' });
    assert.equal(options.method, 'GET');
    return Response.json({ items: [log()], page: 2, size: 20, totalElements: 21, totalPages: 2 });
  });
  const page = await knowledgeApi.questionLogs({ businessId: '10', noAnswer: true, status: 'OPEN', page: 2, size: 20 });
  assert.equal(page.items[0].question, '연차 어디서 신청해요?');
});

test('noAnswer와 status를 생략하면 쿼리에 넣지 않는다', async (t) => {
  t.mock.method(globalThis, 'fetch', async (path) => {
    const url = new URL(path, 'http://localhost');
    assert.equal(url.searchParams.has('noAnswer'), false);
    assert.equal(url.searchParams.has('status'), false);
    return Response.json({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
  });
  await knowledgeApi.questionLogs({ businessId: '10' });
});

test('NLP11 처리·NLP05 예시 추가는 CSRF와 버전·명시 null을 보낸다', async (t) => {
  t.after(clearCsrfToken);
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test-csrf' });
    calls.push({ path, method: options.method, csrf: options.headers.get('X-CSRF-Token'), body: JSON.parse(options.body) });
    return Response.json({ id: 'x', version: 1 });
  });
  await authApi.config();
  await knowledgeApi.createExample('7', '  연차 신청  ');
  await knowledgeApi.updateQuestionLog('1', { status: 'RESOLVED', resolution: null, linkedIntentId: '7', version: 0 });
  assert.deepEqual(calls, [
    { path: '/api/admin/intents/7/examples', method: 'POST', csrf: 'test-csrf', body: { question: '연차 신청' } },
    { path: '/api/admin/question-logs/1', method: 'PATCH', csrf: 'test-csrf', body: { status: 'RESOLVED', resolution: null, linkedIntentId: '7', version: 0 } },
  ]);
});

test('의도·Q&A 쓰기 경로와 버전 충돌 안내', async (t) => {
  t.after(clearCsrfToken);
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test-csrf' });
    if (path === '/api/admin/qa/3') return Response.json({ error: { code: 'VERSION_CONFLICT' } }, { status: 409 });
    if (path === '/api/admin/intents') return Response.json({ error: { code: 'INTENT_KEY_EXISTS' } }, { status: 409 });
    assert.equal(path, '/api/admin/examples/5');
    assert.equal(options.method, 'PATCH');
    return Response.json({ id: '5', active: false, version: 2 });
  });
  await authApi.config();
  assert.equal((await knowledgeApi.updateExample('5', { active: false, version: 1 })).active, false);
  const conflict = await knowledgeApi.updateQa('3', { active: false, version: 0 }).catch(error => error);
  assert.ok(conflict instanceof ApiError);
  assert.match(knowledgeErrorMessage(conflict), /먼저 변경/);
  const exists = await knowledgeApi.createIntent({ businessId: '10', key: 'k', name: 'n', targetType: 'SCREEN', targetKey: '/tasks' }).catch(error => error);
  assert.equal(knowledgeErrorMessage(exists), '이미 등록된 의도 키입니다.');
});

test('지식 관리 검증 오류는 서버 필드 문구를 우선하고 없으면 기존 안내를 표시한다', async (t) => {
  t.after(clearCsrfToken);
  t.mock.method(globalThis, 'fetch', async (path) => {
    if (path === '/api/auth/config') return Response.json({ mode: 'DEMO', csrfToken: 'test-csrf' });
    return Response.json({ error: { code: 'VALIDATION_ERROR', fields: [
      { field: 'targetKey', message: '선택한 문서가 비활성입니다.' },
      { field: 'name', message: '의도 이름을 입력해 주세요.' },
    ] } }, { status: 422 });
  });
  await authApi.config();
  await assert.rejects(
    knowledgeApi.createIntent({ businessId: '10', key: 'k', name: '', targetType: 'DOC', targetKey: '1' }),
    error => knowledgeErrorMessage(error) === 'targetKey: 선택한 문서가 비활성입니다. · name: 의도 이름을 입력해 주세요.',
  );
  assert.match(knowledgeErrorMessage(new ApiError(422, 'VALIDATION_ERROR', '')), /입력값을 확인해 주세요/);
});

test('allPages는 모든 페이지를 모으고 상한에서 잘린 사실을 알린다', async () => {
  const pages = [];
  const load = async (page, size) => { pages.push([page, size]); return { items: [page], page, size, totalElements: 5, totalPages: 5 }; };
  assert.deepEqual(await allPages(load), { items: [1, 2, 3, 4, 5], truncated: false, total: 5 });
  assert.deepEqual(pages[0], [1, 100]);
  assert.deepEqual(await allPages(load, 2), { items: [1, 2], truncated: true, total: 5 });
});

test('질문 로그를 통계 행으로 바꾸고 후보 선택률 분모를 후보 제시 질문으로 둔다', () => {
  const names = new Map([['7', '연차 신청']]);
  const rows = [
    toQuestionStat(log({ id: 'a' }), names),
    toQuestionStat(log({ id: 'b', resultType: 'CANDIDATES', noAnswer: false, intentId: '8', selectedIntentId: '7' }), names),
    toQuestionStat(log({ id: 'c', resultType: 'CANDIDATES', noAnswer: false, intentId: '7' }), names),
    toQuestionStat(log({ id: 'd', resultType: 'ANSWER', noAnswer: true, intentId: '9' }), names),
  ];
  assert.equal(rows[1].intent, '연차 신청');
  assert.equal(rows[3].intent, '삭제·미확인 의도');
  assert.equal(rows[0].intent, null);
  assert.deepEqual(Object.keys(rows[0]).includes('question'), false);
  assert.deepEqual(questionCounts(rows), { total: 4, noAnswer: 2, answered: 2, intents: 2, presented: 2, selected: 1 });
});

test('답 없음 많은 질문은 공백을 정리해 묶고 KST 기간으로 거른다', () => {
  const logs = [
    log({ id: '1', question: '연차  어디서 신청해요?' }),
    log({ id: '2', question: '연차 어디서 신청해요? ', status: 'RESOLVED', createdAt: '2026-11-24T05:00:00Z' }),
    log({ id: '3', question: '택배 어디서 받아요?' }),
    log({ id: '4', question: '회의실 예약', resultType: 'ANSWER', noAnswer: false }),
    log({ id: '5', question: '택배 어디서 받아요?', createdAt: '2026-11-22T15:00:00Z' }),
  ];
  assert.deepEqual(frequentNoAnswerQuestions(logs, { from: '', to: '' }).map(row => [row.question, row.count, row.open]),
    [['연차 어디서 신청해요?', 2, 1], ['택배 어디서 받아요?', 2, 2]]);
  assert.deepEqual(frequentNoAnswerQuestions(logs, { from: '2026-11-24', to: '2026-11-24' }).map(row => row.count), [2, 1]);
  assert.equal(formatKst('2026-11-22T15:00:00Z'), '2026-11-23 00:00');
});
