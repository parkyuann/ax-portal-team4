export type QuestionStat = {
  id: string; businessId: string; createdAt: string; org: string; area: string;
  intent: string | null; resultType: 'ANSWER' | 'DOCUMENTS' | 'SCREEN' | 'CANDIDATES' | 'NO_ANSWER';
  noAnswer: boolean; candidatePresented: boolean; candidateSelected: boolean;
};
export const emptyQuestionFilter = { from: '', to: '', org: '', area: '', intent: '' };
export const kstDay = (value: string) => new Date(new Date(value).getTime() + 32400000).toISOString().slice(0, 10);
export function kstWeek(value: string) {
  const day = new Date(kstDay(value) + 'T00:00:00Z');
  day.setUTCDate(day.getUTCDate() - (day.getUTCDay() + 6) % 7);
  return day.toISOString().slice(0, 10);
}
// Synthetic question snapshots contain no text, user identity or candidate content.
export function questionExamples(businessId: string): QuestionStat[] {
  return businessId !== 'business-1' ? [] : Array.from({ length: 48 }, (_, i) => ({
    id: `question-${i}`, businessId, createdAt: new Date(Date.UTC(2026, 9, 19 + i % 24, i % 24)).toISOString(),
    org: `조직 단위 ${i % 2 + 1}`, area: `영역 ${i % 3 + 1}`, intent: i % 7 === 0 ? null : `의도 ${String(i % 12 + 1).padStart(2, '0')}`,
    resultType: (['ANSWER', 'DOCUMENTS', 'SCREEN', 'CANDIDATES', 'NO_ANSWER'] as const)[i % 5],
    noAnswer: i % 4 === 0, candidatePresented: i % 5 === 3, candidateSelected: i % 5 === 3 && i % 2 === 0,
  }));
}
export function uniqueQuestions(rows: QuestionStat[]) {
  const map = new Map<string, QuestionStat>();
  for (const row of rows) {
    const key = row.businessId + ':' + row.id, old = map.get(key);
    map.set(key, { ...row, noAnswer: row.noAnswer || !!old?.noAnswer || old?.resultType === 'NO_ANSWER',
      candidatePresented: row.candidatePresented || !!old?.candidatePresented,
      candidateSelected: row.candidateSelected || !!old?.candidateSelected });
  }
  return [...map.values()];
}
export function filterQuestions(rows: QuestionStat[], businessId: string, f: typeof emptyQuestionFilter) {
  return uniqueQuestions(rows).filter(r => r.businessId === businessId && (!f.from || kstDay(r.createdAt) >= f.from) && (!f.to || kstDay(r.createdAt) <= f.to) && (!f.org || r.org === f.org) && (!f.area || r.area === f.area) && (!f.intent || (r.intent ?? '미분류') === f.intent));
}
export function questionCounts(rows: QuestionStat[]) {
  const unique = uniqueQuestions(rows), total = unique.length;
  const noAnswer = unique.filter(r => r.resultType === 'NO_ANSWER' || r.noAnswer).length;
  return { total, noAnswer, answered: total - noAnswer, intents: new Set(unique.flatMap(r => r.intent ? [r.intent] : [])).size,
    presented: unique.filter(r => r.candidatePresented).length, selected: unique.filter(r => r.candidatePresented && r.candidateSelected).length };
}
export const questionRatio = (n: number, d: number) => d ? `${(n / d * 100).toFixed(1)}% (${n}/${d})` : '산출 불가 (분모 0건)';
export function intentStatistics(rows: QuestionStat[]) {
  const unique = uniqueQuestions(rows);
  return [...new Set(unique.map(r => r.intent ?? '미분류'))].map(intent => ({ intent, ...questionCounts(unique.filter(r => (r.intent ?? '미분류') === intent)) }))
    .sort((a, b) => b.total - a.total || a.intent.localeCompare(b.intent, 'ko'));
}
export function weeklyStatistics(rows: QuestionStat[]) {
  const unique = uniqueQuestions(rows);
  return [...new Set(unique.map(r => kstWeek(r.createdAt)))].sort().map(week => ({ week, ...questionCounts(unique.filter(r => kstWeek(r.createdAt) === week)) }));
}
export function noAnswerTypes(rows: QuestionStat[]) {
  const unique = uniqueQuestions(rows);
  return [{ label: '결과가 답 없음 (사용자 표시 중복은 1회)', count: unique.filter(r => r.resultType === 'NO_ANSWER').length },
    { label: '그 외 결과의 사용자 답 없음 표시', count: unique.filter(r => r.resultType !== 'NO_ANSWER' && r.noAnswer).length }];
}
