import type { Task } from './types.ts';
// 날짜 전용 값은 시간대로 변환하지 않는다. 마감 없는 업무는 정렬 방향과 무관하게 마지막이다.
export function compareTaskDueDates(
  a: Pick<Task, 'id' | 'dueDate'>,
  b: Pick<Task, 'id' | 'dueDate'>,
  ascending = false,
) {
  if (!a.dueDate && b.dueDate) return 1;
  if (a.dueDate && !b.dueDate) return -1;
  const dateOrder = (a.dueDate ?? '').localeCompare(b.dueDate ?? '');
  return (ascending ? dateOrder : -dateOrder) || String(a.id).localeCompare(String(b.id));
}

const weekdays = ['일', '월', '화', '수', '목', '금', '토'];

export function formatTaskDate(value?: string | null, fallback = '마감 없음') {
  if (!value || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return fallback;
  const date = new Date(value);
  if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== value) return fallback;
  return `${value.slice(5, 7)}.${value.slice(8)}(${weekdays[date.getUTCDay()]})`;
}

const taskTimestampFormat = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  month: '2-digit',
  day: '2-digit',
  weekday: 'short',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

export function formatTaskTimestamp(value: string) {
  const date = new Date(value);
  if (!Number.isFinite(date.getTime())) return '시각 정보 없음';
  const parts = Object.fromEntries(taskTimestampFormat.formatToParts(date).map(({ type, value }) => [type, value]));
  return `${parts.month}.${parts.day}(${parts.weekday}) ${parts.hour}:${parts.minute}`;
}
