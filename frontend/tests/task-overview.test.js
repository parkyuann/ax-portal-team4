import test from 'node:test';
import assert from 'node:assert/strict';
import {
  koreaDate,
  presentTask,
  taskOverview,
  deadlineAdjustment,
  deadlineNotice,
} from '../src/features/tasks/taskOverview.ts';
import { transitionTask } from './fixtures/taskTransitions.ts';

const today = '2026-11-17';
const event = (id) => ({ id, actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-11-17T00:00:00Z' });
const task = {
  id: 'task',
  title: '업무 1',
  course: '과정 1',
  area: '영역 1',
  status: '진행 중',
  dueDate: '2026-11-16',
};

test('한국 자정 경계와 오늘 마감, 잘못된 날짜, 완료 상태를 구분한다', () => {
  assert.equal(koreaDate(new Date('2026-11-16T14:59:59Z')), '2026-11-16');
  assert.equal(koreaDate(new Date('2026-11-16T15:00:00Z')), today);
  assert.equal(presentTask(task, today).overdue, true);
  assert.equal(presentTask({ ...task, dueDate: today }, today).status, '오늘 마감');
  for (const dueDate of [null, '2026-02-30', 'invalid'])
    assert.equal(presentTask({ ...task, dueDate }, today).overdue, false);
  for (const status of ['승인 대기', '완료 · 승인', '완료'])
    assert.equal(presentTask({ ...task, status, overdue: true }, today).overdue, false);
});

test('전체 업무를 집계하고 긴급 업무는 마감 오름차순으로만 표시한다', () => {
  const rows = [
    task,
    { ...task, id: 'earlier', dueDate: '2026-11-01' },
    { ...task, id: 'today', dueDate: today },
    { ...task, id: 'future', dueDate: '2026-11-18' },
    { ...task, id: 'none', dueDate: null },
    { ...task, id: 'done', status: '완료 · 승인' },
  ];
  const summary = taskOverview(rows, today);
  assert.equal(summary.total, 6);
  assert.equal(summary.overdue, 2);
  assert.equal(summary.dueToday, 1);
  assert.deepEqual(
    summary.priority.map((row) => row.id),
    ['earlier', 'task', 'today'],
  );
  assert.deepEqual(summary.courses, [{ name: '과정 1', total: 6, completed: 1 }]);
  assert.equal(rows[0], task);
  assert.deepEqual(taskOverview([], today).courses, []);
});

test('완료와 리더 확인, 취소 후 동일 원본으로 홈 집계와 이력이 갱신된다', () => {
  const done = transitionTask(task, 'COMPLETE', '처리 메모', event('complete'));
  const reviewed = transitionTask(done, 'REVIEW', null, event('review'));
  const cancelled = transitionTask(reviewed, 'CANCEL', '보완 필요', event('cancel'));
  assert.equal(taskOverview([reviewed], today).reviewed, 1);
  assert.equal(taskOverview([reviewed], today).overdue, 0);
  assert.equal(taskOverview([cancelled], today).overdue, 1);
  assert.equal(cancelled.reviewedAt, null);
  assert.deepEqual(
    cancelled.logs.map((log) => log.action),
    ['CANCEL', 'REVIEW', 'COMPLETE'],
  );
  assert.equal(cancelled.logs[2].memo, '처리 메모');
  assert.equal(cancelled.logs[0].actor.name, '예시 사용자');
  assert.equal(cancelled.logs[0].createdAt, event('').createdAt);
});

test('확인이 불필요한 업무는 완료로 처리하고 긴 메모와 중복 제출을 거부한다', () => {
  const done = transitionTask({ ...task, needsReview: false }, 'COMPLETE', '', event('complete'));
  assert.equal(done.status, '완료');
  assert.equal(taskOverview([done], today).completed, 1);
  assert.equal(taskOverview([done], today).pendingReview, 0);
  assert.throws(() => transitionTask(done, 'COMPLETE', '', event('duplicate')));
  assert.throws(() => transitionTask(task, 'COMPLETE', '가'.repeat(1001), event('invalid')));
  assert.equal(transitionTask(task, 'COMPLETE', '가'.repeat(1000), event('valid')).logs[0].memo.length, 1000);
});

test('실제 조정된 날짜만 원래 기한과 영업일 마감, 사유를 표시한다', () => {
  assert.equal(deadlineAdjustment({ ...task, rawDate: task.dueDate, shiftReason: '이전 사유' }), null);
  assert.equal(deadlineAdjustment({ ...task, rawDate: null }), null);
  assert.match(
    deadlineAdjustment({ ...task, rawDate: '2026-11-17', shiftReason: '회사 휴무일' }),
    /원래 기한.*11.17.*영업일 마감.*11.16.*회사 휴무일/,
  );
});

test('F05 할 일 상세 마감 조정 문구에 원래 기한과 당긴 사유를 함께 표시한다', () => {
  const task = {
    id: 't',
    title: '업무 1',
    course: '과정 1',
    area: '영역 1',
    status: '미완료',
    rawDate: '2026-12-25',
    dueDate: '2026-12-24',
  };
  assert.equal(
    deadlineNotice({ ...task, shiftReason: '공휴일' }),
    '원래 기한 12. 25.(금) · 공휴일 → 직전 영업일로 1일 당김',
  );
  assert.equal(deadlineNotice(task), '원래 기한 12. 25.(금) · 직전 영업일로 1일 당김');
  assert.equal(deadlineNotice({ ...task, rawDate: task.dueDate, shiftReason: '공휴일' }), null);
});
