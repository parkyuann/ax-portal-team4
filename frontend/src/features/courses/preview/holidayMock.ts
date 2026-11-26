import { readConfiguration, writeConfiguration } from './configurationStore.ts';
export type Holiday = { id: string; date: string; name: string; source: 'API' | 'MANUAL'; reason?: string };

export const seedHolidays: Holiday[] = [
  { id: 'api-1', date: '2026-10-09', name: '한글날', source: 'API' },
  { id: 'manual-1', date: '2026-11-20', name: '회사 지정 휴무 1', source: 'MANUAL' },
  { id: 'api-2', date: '2026-12-25', name: '성탄절', source: 'API' },
  { id: 'manual-2', date: '2026-12-31', name: '회사 지정 휴무 2', source: 'MANUAL' },
  { id: 'api-3', date: '2027-01-01', name: '신정', source: 'API' },
];
type Storage = Pick<globalThis.Storage, 'getItem' | 'setItem'>;
export function readHolidays(storage?: Storage): Holiday[] {
  return readConfiguration(storage).settings;
}
export function validHolidayDate(date: string) {
  return (
    /^\d{4}-\d{2}-\d{2}$/.test(date) &&
    date >= '2000-01-01' &&
    date <= '2100-12-31' &&
    !Number.isNaN(Date.parse(date)) &&
    new Date(date + 'T00:00:00Z').toISOString().slice(0, 10) === date
  );
}
export function writeHoliday(
  storage: Storage,
  input: { date: string; name: string; id?: string; reason?: string },
  fail = false,
) {
  const rows = readHolidays(storage);
  if (!validHolidayDate(input.date) || !input.name.trim())
    throw new Error('올바른 날짜(2000~2100년)와 휴무일명을 입력해 주세요.');
  if (input.id && !rows.some((row) => row.id === input.id && row.source === 'MANUAL'))
    throw new Error('회사 휴무일만 변경할 수 있습니다.');
  if (rows.some((row) => row.date === input.date && row.id !== input.id)) throw new Error('이미 등록된 날짜입니다.');
  const row: Holiday = {
    id: input.id ?? crypto.randomUUID(),
    date: input.date,
    name: input.name.trim(),
    source: 'MANUAL',
    reason: input.reason?.trim() ?? '',
  };
  if (fail) throw new Error('휴무일 저장에 실패했습니다. 다시 시도해 주세요.');
  const state = readConfiguration(storage);
  state.settings = [...rows.filter((item) => item.id !== row.id), row];
  writeConfiguration(storage, state);
  return row;
}
export function deleteHoliday(storage: Storage, id: string) {
  const rows = readHolidays(storage);
  if (!rows.some((row) => row.id === id && row.source === 'MANUAL'))
    throw new Error('회사 휴무일만 삭제할 수 있습니다.');
  const state = readConfiguration(storage);
  state.settings = rows.filter((row) => row.id !== id);
  writeConfiguration(storage, state);
}
export function holidayCalendar(storage?: Storage): Record<string, string> {
  return Object.fromEntries(readHolidays(storage).map((row) => [row.date, row.name]));
}
