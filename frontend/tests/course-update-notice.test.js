import test from 'node:test';
import assert from 'node:assert/strict';
import { readCourseReviewResult } from '../src/features/courses/courseUpdateNotice.ts';

test('업무 확인 복귀 안내는 재계산 0건을 정상 결과로 표시한다', () => {
  const params = new URLSearchParams('recalculatedCount=0&preservedCompletedCount=21');
  assert.equal(readCourseReviewResult(params), '과정 수정 완료 · 마감 재계산 0건 · 완료 유지 21건');
});

test('복귀 주소의 결과가 누락되거나 올바른 건수가 아니면 안내를 생략한다', () => {
  for (const query of [
    '',
    'recalculatedCount=0',
    'recalculatedCount=0&preservedCompletedCount=-1',
    'recalculatedCount=1.5&preservedCompletedCount=21',
    'recalculatedCount=9007199254740992&preservedCompletedCount=21',
  ]) {
    assert.equal(readCourseReviewResult(new URLSearchParams(query)), '', query);
  }
});
