import assert from 'node:assert/strict';
import test from 'node:test';
import {
  readHolidays,
  writeHoliday,
  deleteHoliday,
  holidayCalendar,
  validHolidayDate,
} from '../src/features/courses/preview/holidayMock.ts';
import { calculatePreviewDeadline } from '../src/features/courses/courseRegistrationResult.ts';
const storage = () => {
  const data = new Map();
  return { getItem: (k) => data.get(k) ?? null, setItem: (k, v) => data.set(k, v) };
};
test('선택 등록 사유를 저장·재조회·수정·삭제할 수 있고 기존 데이터도 읽는다', () => {
  const s = storage();
  assert.equal(readHolidays(s)[0].reason, undefined);
  const row = writeHoliday(s, { date: '2026-11-19', name: '회사 휴무', reason: '  일정 반영\n휴무 안내  ' });
  assert.equal(readHolidays(s).find((r) => r.id === row.id).reason, '일정 반영\n휴무 안내');
  writeHoliday(s, { ...row, reason: '사유 변경' });
  assert.equal(readHolidays(s).find((r) => r.id === row.id).reason, '사유 변경');
  writeHoliday(s, { ...row, reason: '' });
  assert.equal(readHolidays(s).find((r) => r.id === row.id).reason, '');
  const optional = writeHoliday(s, { date: '2026-11-18', name: '사유 없는 휴무' });
  assert.equal(optional.reason, '');
  deleteHoliday(s, row.id);
  assert.ok(!readHolidays(s).some((r) => r.id === row.id));
});
test('날짜 검증·공백·출처 무관 중복·수정 자기 제외·공휴일 보호', () => {
  const s = storage();
  for (const date of ['2026-02-30', '2025-02-29', '1999-12-31', '2101-01-01', 'invalid', ''])
    assert.equal(validHolidayDate(date), false, date);
  assert.equal(validHolidayDate('2028-02-29'), true);
  assert.throws(() => writeHoliday(s, { date: '2026-11-01', name: ' ' }));
  assert.throws(() => writeHoliday(s, { date: '2026-10-09', name: '중복' }), /이미/);
  const row = writeHoliday(s, { date: '2026-12-24', name: ' 휴무 ' });
  assert.equal(row.name, '휴무');
  writeHoliday(s, { ...row, name: '수정' });
  assert.equal(readHolidays(s).find((r) => r.id === row.id).name, '수정');
  assert.throws(() => writeHoliday(s, { id: 'api-1', date: '2026-10-08', name: '수정' }), /회사/);
  assert.throws(() => deleteHoliday(s, 'api-1'), /회사/);
  deleteHoliday(s, row.id);
  assert.ok(!readHolidays(s).some((r) => r.id === row.id));
});
test('저장 실패는 원본 보존·공유 달력은 주말 공휴일 회사휴무일을 연속 당긴다', () => {
  const s = storage();
  const before = readHolidays(s);
  assert.throws(() => writeHoliday(s, { date: '2026-12-24', name: '휴무' }, true), /실패/);
  assert.deepEqual(readHolidays(s), before);
  const row = writeHoliday(s, { date: '2026-12-24', name: '회사 휴무' });
  const result = calculatePreviewDeadline('2026-12-27', 0, holidayCalendar(s));
  assert.equal(result.dueDate, '2026-12-23');
  assert.equal(result.shiftedDays, 4);
  for (const reason of ['일요일', '토요일', '성탄절', '회사 휴무']) assert.ok(result.reason.includes(reason));
  deleteHoliday(s, row.id);
  assert.equal(calculatePreviewDeadline('2026-12-27', 0, holidayCalendar(s)).dueDate, '2026-12-24');
});
