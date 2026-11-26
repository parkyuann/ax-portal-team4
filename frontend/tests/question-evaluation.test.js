import test, { after, before } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';

let server;
let evaluation;

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' });
  evaluation = await server.ssrLoadModule('/src/features/knowledge/questionEvaluation.ts');
});
after(async () => {
  await server?.close();
});

test('제공 평가 CSV의 헤더와 따옴표를 처리하고 빈 라벨은 거부한다', () => {
  assert.deepEqual(evaluation.readEvaluationCases('\uFEFFquestion,expected_intent\r\n"기한, 장소",ANNUAL_LEAVE'), [
    { row: 1, question: '기한, 장소', expected: 'annual_leave' },
  ]);
  assert.throws(() => evaluation.readEvaluationCases('question,expected_intent\r\n질문,'), /기대 의도/);
});

test('바로 답 기준을 조정하면 응답 분기만 변하고 검색 Top-3는 유지된다', () => {
  const thresholds = {
    directAnswersEnabled: false,
    answerThreshold: 0.8,
    candidateThreshold: 0.4,
    passageThreshold: 0.4,
  };
  const rows = [
    {
      row: 1,
      expected: 'annual_leave',
      prediction: {
        rankedIntents: [{ intentKey: 'ANNUAL_LEAVE', score: 0.87, resultType: 'ANSWER' }],
        bestPassageScore: 0.85,
        privacyWarning: false,
        thresholds,
      },
    },
    {
      row: 2,
      expected: '답 없음',
      prediction: {
        rankedIntents: [],
        bestPassageScore: 0.2,
        privacyWarning: false,
        thresholds,
      },
    },
    {
      row: 3,
      expected: '개인정보 경고',
      prediction: {
        rankedIntents: [],
        bestPassageScore: null,
        privacyWarning: true,
        thresholds,
      },
    },
  ];
  assert.deepEqual(evaluation.simulate(rows[0], true, 0.85), { type: 'ANSWER', direct: true });
  assert.deepEqual(evaluation.simulate(rows[0], true, 0.9), { type: 'CANDIDATES', direct: false });
  assert.deepEqual(evaluation.summarizeEvaluation(rows, true, 0.9), {
    supported: 1,
    top3: 1,
    unsupported: 1,
    unanswered: 1,
    privateRows: 1,
    warned: 1,
    ordinary: 2,
    direct: 0,
    errors: 0,
  });
});
