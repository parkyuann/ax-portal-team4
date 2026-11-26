import type { CourseSaveResult } from './courseWrite.ts';

type UpdateCounts = Pick<Extract<CourseSaveResult, { status: 200 }>, 'recalculatedCount' | 'preservedCompletedCount'>;

export function courseUpdateNotice({ recalculatedCount, preservedCompletedCount }: UpdateCounts) {
  return `과정 수정 완료 · 마감 재계산 ${recalculatedCount}건 · 완료 유지 ${preservedCompletedCount}건`;
}

export function courseReviewResultUrl(href: string, counts: UpdateCounts) {
  const url = new URL(href, location.origin);
  url.searchParams.set('recalculatedCount', String(counts.recalculatedCount));
  url.searchParams.set('preservedCompletedCount', String(counts.preservedCompletedCount));
  return url;
}

export function readCourseReviewResult(params: URLSearchParams) {
  const recalculated = params.get('recalculatedCount');
  const preserved = params.get('preservedCompletedCount');
  if (!recalculated || !preserved || !/^\d+$/.test(recalculated) || !/^\d+$/.test(preserved)) return '';
  const recalculatedCount = Number(recalculated);
  const preservedCompletedCount = Number(preserved);
  if (!Number.isSafeInteger(recalculatedCount) || !Number.isSafeInteger(preservedCompletedCount)) return '';
  return courseUpdateNotice({ recalculatedCount, preservedCompletedCount });
}
