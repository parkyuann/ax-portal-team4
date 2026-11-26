import { readCsvTable } from '../../shared/csv.ts';
import { request } from '../../shared/api/http.ts';

export const noAnswer = '답 없음';
export const privacy = '개인정보 경고';

export type Thresholds = {
  directAnswersEnabled: boolean;
  answerThreshold: number;
  candidateThreshold: number;
  passageThreshold: number;
};

export type SavedAnswerThreshold = { answerThreshold: number; version: number };

export function getAnswerThreshold(signal: AbortSignal) {
  return request<SavedAnswerThreshold>('/admin/ask-evaluation/threshold', { signal });
}

export function saveAnswerThreshold(answerThreshold: number, version: number) {
  return request<SavedAnswerThreshold>('/admin/ask-evaluation/threshold', {
    method: 'PUT',
    body: { answerThreshold, version },
  });
}

export type EvaluationCase = { row: number; question: string; expected: string };
export type Prediction = {
  privacyWarning: boolean;
  rankedIntents: { intentKey: string; score: number; resultType: string }[];
  bestPassageScore: number | null;
  thresholds: Thresholds;
};

export type EvaluationRow = { row: number; expected: string; prediction?: Prediction; error?: string };

export function readEvaluationCases(source: string): EvaluationCase[] {
  const { columns, records } = readCsvTable(source, ['question', 'expected_intent']);
  if (!records.length || records.length > 1000) throw new Error('평가 질문은 1개 이상 1000개 이하로 준비해 주세요.');
  const questionIndex = columns.indexOf('question');
  const expectedIndex = columns.indexOf('expected_intent');

  return records.map((record, index) => {
    const question = record[questionIndex];
    const expected = record[expectedIndex].toLowerCase();
    if (!question || question.length > 1000 || !expected) {
      throw new Error(`질문 ${index + 1}의 내용(최대 1000자)과 기대 의도를 확인해 주세요.`);
    }
    return { row: index + 1, question, expected };
  });
}

export function requestEvaluation(businessId: string, question: string, signal: AbortSignal) {
  return request<Prediction>('/admin/ask-evaluation', { method: 'POST', body: { businessId, question }, signal });
}

export function top3Hit(row: EvaluationRow) {
  return row.prediction?.rankedIntents.some((hit) => hit.intentKey.toLowerCase() === row.expected) ?? false;
}

export function simulate(row: EvaluationRow, directEnabled: boolean, answerThreshold: number) {
  const prediction = row.prediction;
  if (!prediction) return { type: 'ERROR', direct: false };
  if (prediction.privacyWarning) return { type: 'PRIVACY_WARNING', direct: false };
  const top = prediction.rankedIntents[0];
  if (directEnabled && top && top.score >= answerThreshold) return { type: top.resultType, direct: true };
  if (top && top.score >= prediction.thresholds.candidateThreshold) return { type: 'CANDIDATES', direct: false };
  if (prediction.bestPassageScore != null && prediction.bestPassageScore >= prediction.thresholds.passageThreshold) {
    return { type: 'DOCUMENTS', direct: false };
  }
  return { type: 'NO_ANSWER', direct: false };
}

export function summarizeEvaluation(rows: EvaluationRow[], directEnabled: boolean, threshold: number) {
  const supported = rows.filter((row) => row.expected !== privacy && row.expected !== noAnswer);
  const unsupported = rows.filter((row) => row.expected === noAnswer);
  const privateRows = rows.filter((row) => row.expected === privacy);
  const ordinary = rows.filter((row) => row.expected !== privacy && !!row.prediction);

  return {
    supported: supported.length,
    top3: supported.filter(top3Hit).length,
    unsupported: unsupported.length,
    unanswered: unsupported.filter((row) => simulate(row, directEnabled, threshold).type === 'NO_ANSWER').length,
    privateRows: privateRows.length,
    warned: privateRows.filter((row) => row.prediction?.privacyWarning).length,
    ordinary: ordinary.length,
    direct: ordinary.filter((row) => simulate(row, directEnabled, threshold).direct).length,
    errors: rows.filter((row) => !!row.error).length,
  };
}
