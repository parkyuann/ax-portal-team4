import assert from 'node:assert/strict';
import test from 'node:test';
import { courseTasks, saveOneOffTask } from '../src/features/courses/preview/courseDetailTasks.ts';
import { savePreviewCourse, readPreviewCourses } from '../src/features/courses/preview/coursePreviewStore.ts';
import { coursePreviewUrl } from '../src/features/courses/preview/coursePreview.ts';
const write = {
  businessId: 'business-1',
  name: 'W16 확인 과정',
  externalKey: 'W16',
  startDate: '2026-11-09',
  endDate: '2026-12-04',
  capacity: 30,
  lengthType: 'SHORT',
  orgUnitId: 'org-1',
  assignees: [{ areaId: 'area-1', userIds: ['user-1'] }],
};
const input = {
  title: '추가 예시 업무',
  stage: '단계 2',
  assigneeId: 'user-2',
  dueDate: '2026-12-27',
  needsReview: true,
  memo: '입력 메모',
};
function setup() {
  let data;
  const storage = {
    getItem: () => data ?? null,
    setItem: (_, v) => {
      data = v;
    },
  };
  const saved = savePreviewCourse(storage, { write });
  return { storage, course: readPreviewCourses(storage).find((c) => c.id === saved.course.id) };
}
test('W14 등록 → W15 결과 → W16 상세에서 생성된 기록과 이동 문맥을 재사용한다', () => {
  const { course } = setup();
  const tasks = courseTasks(course);
  assert.equal(tasks.length, course.registrationTasks.length);
  course.registrationTasks.forEach((original, i) => {
    assert.equal(tasks[i].id, original.id);
    assert.equal(tasks[i].rawDate, original.rawDate);
    assert.equal(tasks[i].dueDate, original.dueDate);
    assert.equal(tasks[i].shiftReason, original.reason);
  });
  const url = coursePreviewUrl(
    'http://localhost/workspace?mode=result&resultState=error&q=확인',
    'business-1',
    course.id,
  );
  assert.equal(url.searchParams.get('courseId'), course.id);
  assert.equal(url.searchParams.get('q'), '확인');
  assert.equal(url.searchParams.has('mode'), false);
});
test('일회성 생성은 선택 과정만 갱신하며 휴일 연속 당김·입력·검토 여부를 보존한다', () => {
  const { storage, course } = setup();
  const before = readPreviewCourses(storage);
  const updated = saveOneOffTask(storage, 'business-1', course.id, input, 'request-1');
  const task = updated.oneOffTasks[0];
  assert.equal(task.rawDate, '2026-12-27');
  assert.equal(task.dueDate, '2026-12-24');
  assert.match(task.shiftReason, /성탄절/);
  assert.equal(task.description, input.memo);
  assert.equal(task.needsReview, true);
  assert.deepEqual(updated.registrationTasks, course.registrationTasks);
  assert.equal(updated.totalTasks, 13);
  assert.deepEqual(
    readPreviewCourses(storage).filter((c) => c.id !== course.id),
    before.filter((c) => c.id !== course.id),
  );
  assert.equal(saveOneOffTask(storage, 'business-1', course.id, input, 'request-1').oneOffTasks.length, 1);
});
test('실패는 저장 내용을 바꾸지 않고 재시도는 하나만 생성하며 잘못된 입력·사업 접근을 차단한다', () => {
  const { storage, course } = setup();
  const before = readPreviewCourses(storage);
  const failing = {
    ...storage,
    setItem() {
      throw new Error('저장 실패');
    },
  };
  assert.throws(() => saveOneOffTask(failing, 'business-1', course.id, input, 'request-1'));
  assert.deepEqual(readPreviewCourses(storage), before);
  assert.throws(() => saveOneOffTask(storage, 'business-2', course.id, input, 'bad'));
  for (const patch of [{ title: ' ' }, { stage: '없는 단계' }, { assigneeId: 'missing' }, { dueDate: '2026-02-30' }])
    assert.throws(() => saveOneOffTask(storage, 'business-1', course.id, { ...input, ...patch }, 'bad'));
  const updated = saveOneOffTask(storage, 'business-1', course.id, input, 'request-1');
  assert.equal(updated.oneOffTasks.length, 1);
  const edited = savePreviewCourse(storage, {
    businessId: 'business-1',
    courseId: course.id,
    patch: { version: updated.version, name: '수정 과정' },
  });
  assert.equal(edited.status, 200);
  assert.equal(readPreviewCourses(storage).find((c) => c.id === course.id).oneOffTasks.length, 1);
});
