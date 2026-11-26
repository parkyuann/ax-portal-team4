import type { QuestionStat } from '../../dev/questionStatistics.ts';
import { kstDay } from '../../dev/questionStatistics.ts';
import type { QuestionLog } from './knowledgeApi.ts';

/**
 * NLP10 질문 로그를 통계 화면 행으로 바꾼다.
 * - 의도: 사용자가 후보에서 고른 의도(selectedIntentId)가 있으면 그것을, 없으면 판정 의도(intentId)를 쓴다.
 * - 후보 제시: resultType이 CANDIDATES인 질문. 후보 선택: 그중 selectedIntentId가 있는 질문.
 * - QuestionLog에는 조직·영역이 없어서 빈 값으로 둔다(통계 화면은 실데이터에서 두 필터를 숨긴다).
 */
export function toQuestionStat(log: QuestionLog, intentNames: ReadonlyMap<string, string>): QuestionStat {
  const intentId = log.selectedIntentId ?? log.intentId;
  const candidatePresented = log.resultType === 'CANDIDATES';
  return {
    id: log.id, businessId: log.businessId, createdAt: log.createdAt, org: '', area: '',
    intent: intentId ? intentNames.get(intentId) ?? '삭제·미확인 의도' : null,
    resultType: log.resultType, noAnswer: log.noAnswer || log.resultType === 'NO_ANSWER',
    candidatePresented, candidateSelected: candidatePresented && !!log.selectedIntentId,
  };
}

const normalize = (question: string) => question.trim().replace(/\s+/g, ' ');

/** F34 "답 없음 많은 질문". 공백을 정리한 같은 문장끼리 묶어 건수 내림차순으로 반환한다. */
export function frequentNoAnswerQuestions(logs: QuestionLog[], range: { from: string; to: string }, limit = 10) {
  const counts = new Map<string, { question: string; count: number; open: number; latest: string }>();
  for (const log of logs) {
    if (!(log.noAnswer || log.resultType === 'NO_ANSWER')) continue;
    const day = kstDay(log.createdAt);
    if ((range.from && day < range.from) || (range.to && day > range.to)) continue;
    const question = normalize(log.question);
    const row = counts.get(question) ?? { question, count: 0, open: 0, latest: log.createdAt };
    row.count += 1;
    if (log.status === 'OPEN') row.open += 1;
    if (log.createdAt > row.latest) row.latest = log.createdAt;
    counts.set(question, row);
  }
  return [...counts.values()].sort((a, b) => b.count - a.count || b.latest.localeCompare(a.latest)).slice(0, limit);
}
