import test from 'node:test';
import assert from 'node:assert/strict';
import { transitionTask } from './fixtures/taskTransitions.ts';
import { isCompleted } from '../src/features/tasks/taskStatus.ts';

test('일정이 바뀐 완료 업무를 취소하면 현재 마감만 갱신한다', () => {
  const previous = { baseDate: '2026-11-04', rawDate: '2026-11-02', dueDate: '2026-11-02' };
  const latest = { baseDate: '2026-11-05', rawDate: '2026-11-03', dueDate: '2026-11-03' };
  const submitted = transitionTask({ ...previous, status: '진행 중' }, 'COMPLETE', '기존 메모', { id: 'c' });
  const cancelled = transitionTask({ ...submitted, scheduleChange: { latestDeadline: latest } }, 'CANCEL', '보완', {
    id: 'x',
  });
  assert.equal(submitted.dueDate, previous.dueDate);
  assert.equal(cancelled.dueDate, latest.dueDate);
  assert.equal(cancelled.baseDate, latest.baseDate);
  assert.equal(cancelled.rawDate, latest.rawDate);
  assert.equal(cancelled.logs[1].dueDate, previous.dueDate);
  assert.equal(cancelled.logs[1].memo, '기존 메모');
});

test('리더 승인은 제출 스냅샷을 보존하고 중복·권한 없는 승인을 차단한다', () => {
  const task = { status: '진행 중', rawDate: '2026-11-01', dueDate: '2026-10-30' };
  const pending = transitionTask(task, 'COMPLETE', '제출 메모', { id: 'complete' });
  const event = { id: 'review', createdAt: '2026-11-04T01:00:00Z', actor: { name: '예시 리더' } };
  const reviewed = transitionTask(pending, 'REVIEW', null, event);
  assert.equal(reviewed.status, '완료 · 승인');
  assert.equal(reviewed.logs[0].action, 'REVIEW');
  assert.equal(reviewed.logs[0].dueDate, task.dueDate);
  assert.equal(reviewed.logs[1].memo, '제출 메모');
  assert.equal(reviewed.logs[1].reviewedAt, event.createdAt);
  assert.equal(pending.logs[0].reviewedAt, null);
  assert.throws(() => transitionTask(reviewed, 'REVIEW', null, event));
  assert.throws(() => transitionTask({ ...pending, permissions: { canReview: false } }, 'REVIEW', null, event));
});

const original = {
  id: '1',
  status: '완료 · 승인',
  dueDate: '2026-10-28',
  logs: [
    { id: 'review', action: 'REVIEW', memo: null },
    {
      id: 'complete',
      action: 'COMPLETE',
      memo: '기존 메모',
      dueDate: '2026-10-28',
      reviewedAt: '2026-10-29T00:00:00Z',
    },
  ],
};
test('완료 목록은 승인 대기를 포함하고 취소·재제출에 따라 갱신된다', () => {
  const pending = { id: '2', status: '승인 대기' };
  const active = { id: '3', status: '진행 중' };
  assert.deepEqual(
    [original, pending, active].filter(isCompleted).map((task) => task.id),
    ['1', '2'],
  );
  const cancelled = transitionTask(original, 'CANCEL', '보완', { id: 'cancel' });
  assert.equal(isCompleted(cancelled), false);
  const resubmitted = transitionTask(cancelled, 'COMPLETE', '보완 완료', { id: 'complete' });
  assert.equal(isCompleted(resubmitted), true);
});
test('취소 사유 저장, 승인 해제, 기존 기록과 원본 보존', () => {
  const result = transitionTask(original, 'CANCEL', '  보완 필요  ', { id: 'cancel' });
  assert.equal(result.status, '진행 중');
  assert.equal(result.logs[0].memo, '보완 필요');
  assert.equal(result.logs[1], original.logs[0]);
  assert.equal(result.logs[2].reviewedAt, null);
  assert.equal(result.logs[2].memo, '기존 메모');
  assert.equal(result.logs[2].dueDate, '2026-10-28');
  assert.ok(original.logs[1].reviewedAt);
  assert.equal(original.logs.length, 2);
});
test('취소 후 재제출과 재취소는 이력을 누적하고 중복 취소를 거부', () => {
  const cancelled = transitionTask(original, 'CANCEL', '보완', { id: 'cancel-1' });
  assert.throws(() => transitionTask(cancelled, 'CANCEL', '중복', {}));
  const complete = transitionTask(cancelled, 'COMPLETE', '보완 완료', { id: 'complete-2' });
  assert.equal(complete.status, '승인 대기');
  assert.throws(() => transitionTask(complete, 'COMPLETE', '', {}));
  const again = transitionTask(complete, 'CANCEL', '추가 보완', { id: 'cancel-2' });
  assert.deepEqual(
    again.logs.map((log) => log.id),
    ['cancel-2', 'complete-2', 'cancel-1', 'review', 'complete'],
  );
});
test('취소 사유 필수 및 길이 경계', () => {
  for (const memo of ['', '  \n ', '가'.repeat(1001)])
    assert.throws(() => transitionTask(original, 'CANCEL', memo, {}));
  assert.equal(transitionTask(original, 'CANCEL', '가'.repeat(1000), {}).logs[0].memo.length, 1000);
});
test('긴급 업무 취소 시 제출 전 상태 복원', () => {
  const task = { id: '2', status: '마감 지남', tone: 'danger', logs: [] };
  const complete = transitionTask(task, 'COMPLETE', '', { id: 'c' });
  const cancel = transitionTask(complete, 'CANCEL', '보완', { id: 'x' });
  assert.equal(cancel.status, '마감 지남');
  assert.equal(cancel.tone, 'danger');
});
