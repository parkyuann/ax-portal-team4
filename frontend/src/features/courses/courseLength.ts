export type CourseLength = 'LONG' | 'SHORT';

/** 이 일수 이상이면 장기다. 서버 Course.LONG_COURSE_DAYS(운영 측 질의응답 42번)와 함께 바꾼다. */
export const LONG_COURSE_DAYS = 180;

const dayMs = 24 * 60 * 60 * 1000;

function toUtcDay(value?: string) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value ?? '');
  if (!match) return undefined;
  const [year, month, day] = match.slice(1).map(Number);
  const time = Date.UTC(year, month - 1, day);
  const date = new Date(time);
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
    ? time
    : undefined;
}

/** 시작일과 종료일을 모두 포함한 달력 일수. 날짜가 비었거나 올바르지 않거나 역전되면 undefined다. */
export function courseDurationDays(startDate?: string, endDate?: string) {
  const start = toUtcDay(startDate);
  const end = toUtcDay(endDate);
  if (start === undefined || end === undefined || end < start) return undefined;
  return Math.round((end - start) / dayMs) + 1;
}

/** 서버 Course.lengthOf와 같은 규칙으로 기간에서 길이 구분을 정한다. */
export function courseLengthOf(startDate?: string, endDate?: string): CourseLength | undefined {
  const days = courseDurationDays(startDate, endDate);
  return days === undefined ? undefined : days >= LONG_COURSE_DAYS ? 'LONG' : 'SHORT';
}

export const courseLengthLabel = (length: CourseLength) => (length === 'LONG' ? '장기' : '단기');

/** 등록·수정 화면에 보일 'N일 · 장기' 문구. 판정할 수 없으면 undefined다. */
export function courseDurationSummary(startDate?: string, endDate?: string) {
  const days = courseDurationDays(startDate, endDate);
  return days === undefined
    ? undefined
    : days + '일 · ' + courseLengthLabel(days >= LONG_COURSE_DAYS ? 'LONG' : 'SHORT');
}

/** 상세 화면용. 유형은 서버 응답값을 그대로 쓰고, 일수와 판정 기준은 참고로 덧붙인다. */
export function courseLengthDetail(course: { lengthType: CourseLength; startDate: string; endDate: string }) {
  const days = courseDurationDays(course.startDate, course.endDate);
  const label = courseLengthLabel(course.lengthType);
  return days === undefined ? label : `${label} · ${days}일 (${LONG_COURSE_DAYS}일 이상 장기)`;
}

/** 서버 TaskTemplate.offsetFor와 같이 길이 구분별 예외 offset이 없으면 기본 offset을 쓴다. */
export function templateOffsetFor(
  template: { offset: number; offsetLong?: number | null; offsetShort?: number | null },
  length: CourseLength,
) {
  return (length === 'LONG' ? template.offsetLong : template.offsetShort) ?? template.offset;
}
