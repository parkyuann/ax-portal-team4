import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  calculatePreviewDeadline,
  generateRegistrationTasks,
} from '../src/features/courses/courseRegistrationResult.ts';
import { savePreviewCourse, readPreviewCourses } from '../src/features/courses/preview/coursePreviewStore.ts';
import { coursePreviewUrl, resolveCourse } from '../src/features/courses/preview/coursePreview.ts';
const write = {
  businessId: 'business-1',
  name: '결과 확인 과정',
  externalKey: 'RESULT-01',
  startDate: '2026-10-09',
  endDate: '2026-12-04',
  capacity: 30,
  lengthType: 'SHORT',
  orgUnitId: 'org-1',
  assignees: [{ areaId: 'area-1', userIds: ['user-1', 'user-2'] }],
};
test('원계산일에 달력 일수를 더하고 주말·휴일 연속 구간은 직전 영업일로 당긴다', () => {
  assert.equal(calculatePreviewDeadline('2026-10-31', 0).dueDate, '2026-10-30');
  assert.equal(calculatePreviewDeadline('2026-12-04', -5).dueDate, '2026-11-27');
  const holiday = calculatePreviewDeadline('2026-10-11', -2);
  assert.equal(holiday.rawDate, '2026-10-09');
  assert.equal(holiday.dueDate, '2026-10-08');
  assert.match(holiday.reason, /한글날/);
  const chain = calculatePreviewDeadline('2026-12-27', 0);
  assert.equal(chain.shiftedDays, 3);
  assert.match(chain.reason, /성탄절/);
  assert.equal(calculatePreviewDeadline('2026-12-04', -2).dueDate, '2026-12-02');
});
test('저장 결과 재조회·공동 담당·미배정·사업 범위·중복 등록을 검증한다', () => {
  let data = null;
  const storage = {
    getItem: () => data,
    setItem: (_, value) => {
      data = value;
    },
  };
  const saved = savePreviewCourse(storage, { write });
  assert.equal(saved.status, 201);
  const course = readPreviewCourses(storage).find((c) => c.id === saved.course.id);
  assert.deepEqual(course.registrationTasks, generateRegistrationTasks(write));
  assert.equal(course.totalTasks, course.registrationTasks.length);
  assert.equal(course.registrationTasks.filter((t) => t.assignees.length === 2).length, 8);
  assert.equal(course.registrationTasks.filter((t) => !t.assignees.length).length, 4);
  assert.equal(resolveCourse(readPreviewCourses(storage), 'business-2', course.id).status, 403);
  assert.equal(savePreviewCourse(storage, { write }).status, 409);
  assert.equal(readPreviewCourses(storage).length, 9);
  assert.equal(generateRegistrationTasks({ ...write, assignees: [] }).filter((t) => t.assignees.length).length, 0);
});
test('결과에서 상세와 목록 이동 시 재현용 오류 상태를 지우고 목록 필터를 유지한다', () => {
  const url = coursePreviewUrl(
    'http://localhost/workspace?mode=result&resultState=error&saveState=error&q=검색&page=2',
    'business-1',
    'new-course',
  );
  assert.equal(url.searchParams.has('mode'), false);
  assert.equal(url.searchParams.has('resultState'), false);
  assert.equal(url.searchParams.has('saveState'), false);
  assert.equal(url.searchParams.get('q'), '검색');
  assert.equal(url.searchParams.get('page'), '2');
});
