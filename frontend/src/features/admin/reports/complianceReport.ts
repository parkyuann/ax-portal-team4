import { courseTasks } from '../../courses/preview/courseDetailTasks.ts';
import type { PreviewCourse } from '../../courses/preview/coursePreviewStore.ts';
import { isCompleted } from '../../tasks/taskStatus.ts';

export const kstDate = (now: Date) => new Date(now.getTime() + 9 * 3600000).toISOString().slice(0, 10);
export type ReportFilter = { from: string; to: string; org: string; area: string; course: string; assignee: string };
export const emptyReportFilter: ReportFilter = { from: '', to: '', org: '', area: '', course: '', assignee: '' };
export function reportRows(courses: PreviewCourse[], businessId: string) {
  return courses
    .filter((c) => c.businessId === businessId)
    .flatMap((c) =>
      courseTasks(c).map((task) => ({
        ...task,
        key: c.id + ':' + task.id,
        courseId: c.id,
        org: c.orgUnitName,
      })),
    );
}
export type ReportRow = ReturnType<typeof reportRows>[number];
export function filterReport(rows: ReportRow[], f: ReportFilter) {
  return rows.filter(
    (r) =>
      (!f.org || r.org === f.org) &&
      (!f.area || r.area === f.area) &&
      (!f.course || r.courseId === f.course) &&
      (!f.assignee || (r.assigneeName ?? '미배정') === f.assignee) &&
      (!(f.from || f.to) || (!!r.dueDate && (!f.from || r.dueDate >= f.from) && (!f.to || r.dueDate <= f.to))),
  );
}
export const isOverdue = (r: ReportRow, day: string) => !isCompleted(r) && !!r.dueDate && r.dueDate < day;
export function reportCounts(rows: ReportRow[], day: string) {
  const done = rows.filter(isCompleted).length;
  return {
    total: rows.length,
    done,
    incomplete: rows.length - done,
    overdue: rows.filter((r) => isOverdue(r, day)).length,
    rate: rows.length ? Math.round((done / rows.length) * 100) : 0,
  };
}
export function reviewLabel(r: ReportRow) {
  return r.status === '완료 · 승인'
    ? '확인 완료'
    : r.status === '승인 대기'
      ? '확인 대기'
      : r.needsReview
        ? '완료 전'
        : '대상 아님';
}
export function reportCsv(rows: ReportRow[], f: ReportFilter, at: string, scope: string) {
  const cell = (value: string) =>
    '"' +
    (/^[\s\uFEFF]*[=+@-]/u.test(value) || /^[\t\r\n]/.test(value) ? "'" + value : value).replaceAll('"', '""') +
    '"';
  return (
    '\uFEFF' +
    [
      ['기준 시각 KST', at, '접근 범위', scope],
      ['조회 조건', JSON.stringify(f), 'CSV 범위', '필터 결과 전체 (상세 탭·페이지와 무관)'],
      ['업무', '과정', '조직', '영역', '담당자', '마감일', '완료', '리더 확인'],
      ...rows.map((r) => [
        r.title,
        r.course,
        r.org,
        r.area,
        r.assigneeName ?? '미배정',
        r.dueDate ?? '마감 없음',
        isCompleted(r) ? '완료' : '미완료',
        reviewLabel(r),
      ]),
    ]
      .map((row) => row.map(cell).join(','))
      .join('\r\n')
  );
}
