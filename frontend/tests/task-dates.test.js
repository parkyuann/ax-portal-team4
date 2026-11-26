import test from 'node:test';
import assert from 'node:assert/strict';
import { compareTaskDueDates, formatTaskDate, formatTaskTimestamp } from '../src/features/tasks/taskDates.ts';
import { transitionTask } from './fixtures/taskTransitions.ts';

const tasks = [
  { id: 'none', dueDate: null },
  { id: 'later', dueDate: '2026-11-04' },
  { id: 'earlier', dueDate: '2026-10-30' },
];
test('마감 없음은 오름차순과 내림차순 모두 마지막', () => {
  assert.deepEqual(
    [...tasks].sort((a, b) => compareTaskDueDates(a, b, true)).map((task) => task.id),
    ['earlier', 'later', 'none'],
  );
  assert.deepEqual(
    [...tasks].sort(compareTaskDueDates).map((task) => task.id),
    ['later', 'earlier', 'none'],
  );
});
test('같은 마감과 마감 없는 업무는 ID로 순서를 고정', () => {
  for (const dueDate of [null, '2026-11-04']) {
    const rows = [
      { id: 'b', dueDate },
      { id: 'a', dueDate },
    ];
    assert.deepEqual(
      rows.sort(compareTaskDueDates).map((task) => task.id),
      ['a', 'b'],
    );
  }
});
test('상시 업무의 완료와 취소 이력에 가짜 마감일을 만들지 않는다', () => {
  const task = { id: 'none', dueDate: null, rawDate: null, status: '진행 중' };
  const completed = transitionTask(task, 'COMPLETE', '처리 완료', { id: 'c' });
  const cancelled = transitionTask(completed, 'CANCEL', '추가 확인', { id: 'x' });
  assert.equal(cancelled.dueDate, null);
  assert.ok(cancelled.logs.every((log) => log.rawDate === null && log.dueDate === null));
});

test('마감일과 처리 시각은 같은 날짜 표기를 사용하며 처리 시각은 한국 시간으로 표시한다', () => {
  assert.equal(formatTaskDate('2026-11-06'), '11.06(금)');
  assert.equal(formatTaskDate(null), '마감 없음');
  assert.equal(formatTaskDate('2026-02-30'), '마감 없음');
  assert.equal(formatTaskTimestamp('2026-11-05T15:05:00Z'), '11.06(금) 00:05');
});
