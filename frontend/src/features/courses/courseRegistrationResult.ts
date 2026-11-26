import { holidayCalendar } from './preview/holidayMock.ts';
import type { CourseWrite } from './courseWrite.ts';
import { users } from './courseWrite.ts';

// 개발용 고정 템플릿·휴일 예시. 운영 템플릿/공휴일 API를 대신하지 않는다.
export const mockHolidays: Record<string, string> = {
  '2026-10-09': '한글날',
  '2026-12-25': '성탄절',
  '2027-01-01': '신정',
};
export function calculatePreviewDeadline(
  baseDate: string,
  offset: number,
  holidays = holidayCalendar(typeof sessionStorage === 'undefined' ? undefined : sessionStorage),
) {
  const date = new Date(baseDate + 'T00:00:00Z');
  date.setUTCDate(date.getUTCDate() + offset);
  const rawDate = date.toISOString().slice(0, 10);
  const reasons: string[] = [];
  while (date.getUTCDay() === 0 || date.getUTCDay() === 6 || holidays[date.toISOString().slice(0, 10)]) {
    reasons.push(holidays[date.toISOString().slice(0, 10)] || (date.getUTCDay() === 0 ? '일요일' : '토요일'));
    date.setUTCDate(date.getUTCDate() - 1);
  }
  const dueDate = date.toISOString().slice(0, 10);
  const shiftedDays = Math.round((Date.parse(rawDate) - date.getTime()) / 86400000);
  return {
    rawDate,
    dueDate,
    shiftedDays,
    reason: reasons.length ? `${reasons.join(' · ')} → 직전 영업일 · ${shiftedDays}일 당김` : '영업일 · 원계산일 유지',
  };
}

export function generateRegistrationTasks(fields: CourseWrite) {
  return Array.from({ length: 12 }, (_, index) => {
    const areaId = index < 8 ? 'area-1' : 'area-2';
    const baseLabel = index < 6 ? '과정 시작일' : '과정 종료일';
    const baseDate = index < 6 ? fields.startDate : fields.endDate;
    const offset = index % 6 === 0 ? 0 : -(index % 6);
    const names = users
      .filter((user) => fields.assignees.some((group) => group.areaId === areaId && group.userIds.includes(user.value)))
      .map((user) => user.label);
    return {
      id: `generated-${index + 1}`,
      templateId: `template-${index + 1}`,
      title: `예시 할 일 ${index + 1}`,
      templateVersion: '목업 v1',
      areaId,
      baseLabel,
      baseDate,
      offset,
      assignees: names,
      ...calculatePreviewDeadline(baseDate, offset),
    };
  });
}
export type RegistrationTask = ReturnType<typeof generateRegistrationTasks>[number];
