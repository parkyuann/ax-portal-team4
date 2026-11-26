import test from 'node:test';
import assert from 'node:assert/strict';
import {
  reportRows,
  reportCounts,
  filterReport,
  emptyReportFilter,
  kstDate,
  reportCsv,
  reviewLabel,
} from '../src/features/admin/reports/complianceReport.ts';
import { seedCourses } from '../src/features/courses/preview/coursePreviewStore.ts';
import { courseTasks } from '../src/features/courses/preview/courseDetailTasks.ts';

test('사업 범위를 제한하고 실제 과정 업무 배열을 집계한다', () => {
  const rows = reportRows(seedCourses, 'business-1');
  assert.equal(rows.length, seedCourses.flatMap(courseTasks).length);
  assert.deepEqual(reportRows(seedCourses, 'business-2'), []);
  assert.equal(reportCounts([], '2026-11-11').rate, 0);
});
test('KST 경계와 완료/확인 분리, 당일/무기한 제외 규칙', () => {
  assert.equal(kstDate(new Date('2026-11-10T14:59:59Z')), '2026-11-10');
  assert.equal(kstDate(new Date('2026-11-10T15:00:00Z')), '2026-11-11');
  const base = reportRows(seedCourses, 'business-1')[0];
  const rows = [
    { ...base, dueDate: '2026-11-10', status: '승인 대기' },
    { ...base, dueDate: '2026-11-10', status: '진행 중' },
    { ...base, dueDate: '2026-11-11', status: '진행 중' },
    { ...base, dueDate: null, status: '진행 중' },
  ];
  assert.deepEqual(reportCounts(rows, '2026-11-11'), { total: 4, done: 1, incomplete: 3, overdue: 1, rate: 25 });
  assert.equal(reviewLabel(rows[0]), '확인 대기');
  assert.equal(filterReport(rows, { ...emptyReportFilter, from: '2026-11-10', to: '2026-11-11' }).length, 3);
  assert.equal(filterReport(rows, emptyReportFilter).length, 4);
});
test('교차 필터와 CSV 대상 일치, UTF-8 및 수식/인용부호/개행 보호', () => {
  const all = reportRows(seedCourses, 'business-1');
  const first = all[0];
  const f = {
    ...emptyReportFilter,
    org: first.org,
    area: first.area,
    course: first.courseId,
    assignee: first.assigneeName,
  };
  const rows = filterReport(all, f);
  assert.ok(rows.length);
  assert.ok(
    rows.every((r) => r.org === f.org && r.area === f.area && r.courseId === f.course && r.assigneeName === f.assignee),
  );
  const csv = reportCsv(rows, f, '2026-11-11 KST', '사업 1');
  assert.equal(Buffer.from(csv, 'utf8').toString('utf8'), csv);
  assert.equal(csv.charCodeAt(0), 0xfeff);
  assert.equal(csv.split('\r\n').length - 3, rows.length);
  const hostile = reportCsv(
    [{ ...first, title: ' =SUM(1,2)', course: '+수식', assigneeName: '@함수', org: '-1', area: '한글"\n내용' }],
    f,
    '',
    '',
  );
  for (const text of ["' =SUM", "'+수식", "'@함수", "'-1", '한글""\n내용']) assert.ok(hostile.includes(text));
  assert.equal(filterReport(all, { ...f, org: '없는 조직' }).length, 0);
});
