import test from 'node:test';
import assert from 'node:assert/strict';
import { courseCalendar } from '../src/features/assignee/courseCalendar.ts';

test('과정 일정의 지난 날·남은 날은 날짜 경계와 과정 기간을 따른다', () => {
  assert.deepEqual(courseCalendar('2026-10-30', '2026-11-23', '2026-11-17'), { elapsed: 18, remaining: 6 });
  assert.deepEqual(courseCalendar('2026-10-30', '2026-11-23', '2026-10-29'), { elapsed: 0, remaining: 24 });
  assert.deepEqual(courseCalendar('2026-10-30', '2026-11-23', '2026-11-24'), { elapsed: 24, remaining: 0 });
  assert.deepEqual(courseCalendar('2026-11-17', '2026-11-17', '2026-11-17'), { elapsed: 0, remaining: 0 });
  assert.equal(courseCalendar('2026-11-23', '2026-10-30', '2026-11-17'), null);
  assert.equal(courseCalendar('2026-02-30', '2026-03-10', '2026-03-01'), null);
});
