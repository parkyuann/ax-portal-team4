import test from 'node:test';
import assert from 'node:assert/strict';
import {
  auditExamples,
  emptyAuditFilter,
  filterAudit,
  sortAudit,
  taskAudit,
  userAudit,
} from '../src/features/admin/reports/auditLogs.ts';
import { auditLogToRow } from '../src/features/admin/reports/auditApi.ts';

test('과정 변경 감사 로그는 알려진 키와 과정 유형을 번역하고 나머지 값은 보존한다', () => {
  const row = auditLogToRow({
    id: '1',
    businessId: '1',
    action: 'COURSE_UPDATE',
    targetType: 'COURSE',
    targetId: '11',
    actorId: '1',
    createdAt: '2026-11-26T00:00:00Z',
    changes: [
      { field: 'startDate', before: '2026-11-11', after: '2026-11-11' },
      { field: 'endDate', before: '2026-12-11', after: '2026-12-18' },
      { field: 'length', before: 'SHORT', after: 'LONG' },
      { field: 'recalculated', before: null, after: 10 },
      { field: 'preservedCompleted', before: null, after: 21 },
      { field: 'constructor', before: 'SHORT', after: false },
    ],
  });
  assert.deepEqual(row.changes, [
    { field: '시작일', before: '2026-11-11', after: '2026-11-11' },
    { field: '종료일', before: '2026-12-11', after: '2026-12-18' },
    { field: '과정 유형', before: '단기', after: '장기' },
    { field: '마감 재계산 건수', before: '—', after: '10' },
    { field: '완료 유지 건수', before: '—', after: '21' },
    { field: 'constructor', before: 'SHORT', after: 'false' },
  ]);
});
test('Q&A 활성 상태 변경은 전후 값을 표시하고 이전 기록의 값 누락을 구분한다', () => {
  const row = { action: 'QA_UPDATE' };
  const changes = (before, after) =>
    auditLogToRow({
      ...row,
      changes: [{ field: 'active', before, after }],
    }).changes[0];
  assert.deepEqual(changes('true', 'false'), {
    field: '활성 상태',
    before: '활성',
    after: '비활성',
    valuesUnrecorded: false,
  });
  assert.deepEqual(changes(null, null), {
    field: '활성 상태',
    before: '—',
    after: '—',
    valuesUnrecorded: true,
  });
});

test('KST 날짜 경계와 교차 필터', () => {
  const r = { ...auditExamples('business-1')[0], createdAt: '2026-11-10T15:00:00Z' };
  assert.equal(
    filterAudit([r], {
      ...emptyAuditFilter,
      from: '2026-11-11',
      to: '2026-11-11',
      action: r.action,
      org: r.org,
      actor: '시스템',
    }).length,
    1,
  );
  assert.equal(filterAudit([r], { ...emptyAuditFilter, to: '2026-11-10' }).length, 0);
  assert.deepEqual(auditExamples('business-2'), []);
});
test('최신순과 동일 시각 ID 정렬, 중복 원본 제외', () => {
  const rows = auditExamples('business-1');
  assert.equal(sortAudit([...rows, ...rows]).length, 14);
  const a = { ...rows[0], id: 'a' },
    b = { ...rows[0], id: 'b' };
  assert.deepEqual(
    sortAudit([b, a]).map((r) => r.id),
    ['a', 'b'],
  );
});
test('완료 취소와 승인 해제 예시를 독립 연관 기록으로 보존', () => {
  const rows = auditExamples('business-1');
  const unreview = rows.find((r) => r.action === 'UNREVIEW');
  assert.equal(rows.find((r) => r.id === unreview.related).action, 'CANCEL');
});
test('TaskEvent의 reviewedAt을 별도 이력으로 중복 생성하지 않고 자유 입력을 제외', () => {
  const rows = taskAudit(
    [
      {
        id: 'task-1',
        title: 'private',
        course: 'private',
        area: 'private',
        status: '완료',
        logs: [
          {
            id: 'event-1',
            action: 'COMPLETE',
            actor: { id: 'user-1', name: 'private' },
            createdAt: '2026-11-10T00:00:00Z',
            memo: 'secret-token',
            reviewedAt: '2026-11-10T01:00:00Z',
            password: 'secret-token',
          },
        ],
      },
    ],
    'business-1',
  );
  assert.equal(rows.length, 1);
  assert.ok(!JSON.stringify(rows).includes('secret-token'));
  assert.ok(!JSON.stringify(rows).includes('private'));
});
test('사용자 이력의 레거시 시각 제외·민감 필드 제외', () => {
  const rows = userAudit(
    {
      history: [
        { id: 'old', action: '승인', at: '26. 11. 10.' },
        {
          id: 'new',
          action: '권한 변경',
          createdAt: '2026-11-10T00:00:00Z',
          targetId: 'user-1',
          name: 'private',
          reason: 'secret',
          token: 'secret',
        },
      ],
    },
    'business-1',
  );
  assert.equal(rows.length, 1);
  assert.equal(rows[0].action, 'ROLE');
  assert.ok(!JSON.stringify(rows).includes('secret'));
  assert.equal(rows[0].actorId, '실행자 미기록');
});
