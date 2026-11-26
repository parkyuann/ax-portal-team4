import dayjs from 'dayjs';
import { calculatePreviewDeadline } from './courseRegistrationResult.ts';
import type { Template } from './templateVersions.ts';
import type { CourseFields } from './courseWrite.ts';
import { courseLengthOf, templateOffsetFor } from './courseLength.ts';
import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';

export type ScheduleRow = {
  id: string;
  title: string;
  areaId: string;
  basis: string;
  rawDate: string;
  dueDate: string;
  reason: string;
};
export type SchedulePreview = { total: number; changes: ScheduleRow[] };
const dateFormat = 'YYYY-MM-DD';

// 서버 DueDateCalculator·MonthlyCycleCalculator와 같은 규칙을 사용하므로 변경할 때 함께 수정한다.
// 길이 구분은 입력값이 아니라 기간으로 정한다(서버 Course.lengthOf). 판정할 수 없는 기간은 미리보기를 만들지 않는다.
export async function previewCourseSchedule(
  businessId: string,
  fields: CourseFields,
  signal: AbortSignal,
): Promise<SchedulePreview> {
  const length = courseLengthOf(fields.startDate, fields.endDate);
  if (!length) throw new Error('시작일과 종료일을 확인해 주세요.');
  const templates: Template[] = [];
  let totalPages = 1;
  for (let page = 1; page <= totalPages; page += 1) {
    const result = await request<Page<Template>>(
      '/admin/templates?' + queryString({ businessId, active: 'true', page, size: 100 }),
      { signal },
    );
    templates.push(...result.items.filter((item) => item.active));
    totalPages = result.totalPages;
  }

  const start = dayjs(fields.startDate);
  const end = dayjs(fields.endDate);
  const cycles: string[] = [];
  if (templates.some((template) => template.base === 'CYCLE_END')) {
    for (let current = start; !current.isAfter(end);) {
      const nextMonth = current.add(1, 'month');
      const boundary = nextMonth.date() === current.date() ? nextMonth.subtract(1, 'day') : nextMonth;
      const cycleEnd = boundary.isAfter(end) ? end : boundary;
      cycles.push(cycleEnd.format(dateFormat));
      current = cycleEnd.add(1, 'day');
    }
  }

  const scheduled = templates.flatMap((template) => {
    if (template.base === 'ALWAYS') return [];
    const bases =
      template.base === 'CYCLE_END' ? cycles : [template.base === 'START' ? fields.startDate : fields.endDate];
    const offset = templateOffsetFor(template, length);
    return bases.map((base, index) => ({ template, base, index, offset, rawDate: dayjs(base).add(offset, 'day') }));
  });
  const total = scheduled.length + templates.filter((template) => template.base === 'ALWAYS').length;
  const years = new Set<number>();
  for (const { rawDate } of scheduled) {
    for (let year = rawDate.subtract(366, 'day').year(); year <= rawDate.year(); year += 1) {
      if (year < 2000 || year > 2100) throw new Error('공휴일 조회 가능 기간을 벗어났습니다.');
      years.add(year);
    }
  }
  const holidayLists = await Promise.all(
    [...years].map((year) =>
      request<{ items: { date: string; name: string }[] }>('/admin/holidays?year=' + year, { signal }),
    ),
  );
  const holidays = Object.fromEntries(
    holidayLists.flatMap((result) => result.items.map((row) => [row.date, row.name])),
  );
  const changes = scheduled.flatMap(({ template, base, index, offset }) => {
    const result = calculatePreviewDeadline(base, offset, holidays);
    if (result.shiftedDays > 366) throw new Error('마감일 조정 범위를 벗어났습니다.');
    if (!result.shiftedDays) return [];
    return [
      {
        id: template.id + ':' + index,
        title: template.name,
        areaId: template.areaId,
        basis:
          template.base === 'START' ? '시작일' : template.base === 'END' ? '종료일' : index + 1 + '차 월 주기 종료일',
        ...result,
      },
    ];
  });
  return { total, changes };
}
