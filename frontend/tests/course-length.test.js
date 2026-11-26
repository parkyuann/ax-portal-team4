import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';
import {
  courseDurationDays,
  courseDurationSummary,
  courseLengthDetail,
  courseLengthOf,
  templateOffsetFor,
} from '../src/features/courses/courseLength.ts';
import { previewCourseSchedule } from '../src/features/courses/courseSchedulePreview.ts';

const originalFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = originalFetch;
});
const json = (value) =>
  new Response(JSON.stringify(value), { status: 200, headers: { 'Content-Type': 'application/json' } });

test('시작일·종료일을 포함한 일수로 180일 이상은 장기, 179일 이하는 단기로 판정한다', () => {
  assert.equal(courseDurationDays('2027-01-01', '2027-01-01'), 1);
  assert.equal(courseDurationSummary('2027-01-01', '2027-06-28'), '179일 · 단기');
  assert.equal(courseDurationSummary('2027-01-01', '2027-06-29'), '180일 · 장기');
  assert.equal(courseDurationSummary('2027-01-31', '2027-07-31'), '182일 · 장기');
  assert.equal(courseLengthOf('2027-01-01', '2027-06-28'), 'SHORT');
  assert.equal(courseLengthOf('2027-01-01', '2027-06-29'), 'LONG');
  // 윤년 2월을 포함해도 달력 일수로 센다
  assert.equal(courseDurationDays('2028-02-01', '2028-03-01'), 30);
});

test('날짜가 비었거나 올바르지 않거나 종료일이 시작일보다 앞서면 판정하지 않는다', () => {
  for (const [start, end] of [
    [undefined, '2027-07-31'],
    ['2027-01-31', ''],
    ['2027-02-30', '2027-07-31'],
    ['2027-07-31', '2027-07-30'],
  ]) {
    assert.equal(courseDurationDays(start, end), undefined);
    assert.equal(courseLengthOf(start, end), undefined);
    assert.equal(courseDurationSummary(start, end), undefined);
  }
});

test('길이 구분별 예외 offset이 없으면 기본 offset을 쓴다', () => {
  const template = { offset: 3, offsetLong: 10, offsetShort: null };
  assert.equal(templateOffsetFor(template, 'LONG'), 10);
  assert.equal(templateOffsetFor(template, 'SHORT'), 3);
  assert.equal(templateOffsetFor({ offset: -2, offsetLong: 0 }, 'LONG'), 0);
});

test('등록 미리보기는 입력 lengthType이 아니라 기간으로 판정한 구분의 offset을 적용한다', async () => {
  const templates = [
    {
      id: 'template-1',
      name: '예시 업무 1',
      areaId: 'area-1',
      base: 'START',
      active: true,
      offset: 0,
      offsetShort: 0,
      offsetLong: 5,
    },
  ];
  globalThis.fetch = async (url) =>
    String(url).includes('/admin/templates')
      ? json({ items: templates, page: 1, size: 100, totalItems: 1, totalPages: 1 })
      : json({ items: [] });
  // 2027-02-01은 월요일: 단기 offset 0은 영업일, 장기 offset 5는 토요일이라 금요일로 당겨진다
  const base = { name: '과정', capacity: 0, orgUnitId: 'org-1', assignees: [], startDate: '2027-02-01' };
  const signal = new AbortController().signal;

  const short = await previewCourseSchedule(
    'business-1',
    { ...base, endDate: '2027-07-29', lengthType: 'LONG' },
    signal,
  );
  assert.deepEqual(short, { total: 1, changes: [] });

  const long = await previewCourseSchedule(
    'business-1',
    { ...base, endDate: '2027-07-30', lengthType: 'SHORT' },
    signal,
  );
  assert.equal(long.changes.length, 1);
  assert.equal(long.changes[0].rawDate, '2027-02-06');
  assert.equal(long.changes[0].dueDate, '2027-02-05');

  await assert.rejects(previewCourseSchedule('business-1', { ...base, endDate: '2027-01-31' }, signal));
  await assert.rejects(previewCourseSchedule('business-1', { ...base, startDate: '', endDate: '2027-07-30' }, signal));
});

test('상세의 과정 유형은 서버 응답값에 기간 일수와 판정 기준을 덧붙인다', () => {
  assert.equal(
    courseLengthDetail({ lengthType: 'LONG', startDate: '2027-01-31', endDate: '2027-07-31' }),
    '장기 · 182일 (180일 이상 장기)',
  );
  assert.equal(
    courseLengthDetail({ lengthType: 'SHORT', startDate: '2027-01-01', endDate: '2027-06-28' }),
    '단기 · 179일 (180일 이상 장기)',
  );
});

test('개발용 미리보기 저장소도 요청 lengthType을 무시하고 기간으로 구분을 정한다', async () => {
  const { readPreviewCourses, savePreviewCourse } =
    await import('../src/features/courses/preview/coursePreviewStore.ts');
  let saved = null;
  const storage = {
    getItem: () => saved,
    setItem: (_, value) => {
      saved = value;
    },
  };
  const write = {
    businessId: 'business-1',
    externalKey: 'LEN-01',
    name: '기간 판정 과정',
    capacity: 0,
    orgUnitId: 'org-1',
    assignees: [],
    startDate: '2027-01-31',
    endDate: '2027-07-31',
    lengthType: 'SHORT',
  };
  const created = savePreviewCourse(storage, { write });
  assert.equal(created.status, 201);
  const course = readPreviewCourses(storage).find((row) => row.id === created.course.id);
  assert.equal(course.lengthType, 'LONG');
  const updated = savePreviewCourse(storage, {
    businessId: 'business-1',
    courseId: course.id,
    patch: { endDate: '2027-07-28', version: course.version },
  });
  assert.equal(updated.status, 200);
  assert.equal(readPreviewCourses(storage).find((row) => row.id === course.id).lengthType, 'SHORT');
});
