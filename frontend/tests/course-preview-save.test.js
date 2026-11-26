import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readPreviewCourses, savePreviewCourse } from '../src/features/courses/preview/coursePreviewStore.ts';

function mockStorage() {
  let saved = null;
  return {
    getItem: () => saved,
    setItem: (_, value) => {
      saved = value;
    },
  };
}

const write = {
  businessId: 'business-1',
  externalKey: 'NEW-01',
  name: '신규 과정',
  startDate: '2026-11-10',
  endDate: '2026-12-01',
  capacity: 0,
  lengthType: 'SHORT',
  orgUnitId: 'org-2',
  assignees: [{ areaId: 'area-1', userIds: ['user-1', 'user-2'] }],
};

test('등록 결과와 공동 담당자를 재조회하고 외부 키는 사업별로 검사한다', () => {
  const storage = mockStorage();
  const created = savePreviewCourse(storage, { write });
  assert.equal(created.status, 201);
  assert.equal(created.generatedTaskCount, 12);
  const saved = readPreviewCourses(storage).find((row) => row.id === created.course.id);
  assert.deepEqual(saved.assignments, write.assignees);
  assert.equal(saved.capacity, 0);
  assert.equal(saved.status, 'UPCOMING');
  const duplicate = savePreviewCourse(storage, { write: { ...write, externalKey: ' NEW-01 ' } });
  assert.equal(duplicate.status, 409);
  assert.equal(duplicate.code, 'EXTERNAL_KEY_EXISTS');
  assert.equal(readPreviewCourses(storage).length, 9);
  assert.equal(savePreviewCourse(storage, { write: { ...write, businessId: 'business-2' } }).status, 201);
});

test('필수값·기간·정원·중복 영역 오류와 저장 실패에서 기존 상태를 유지한다', () => {
  const storage = mockStorage();
  const initial = readPreviewCourses(storage);
  for (const [override, field] of [
    [{ name: ' ' }, 'name'],
    [{ externalKey: '' }, 'externalKey'],
    [{ startDate: '2026-02-30' }, 'startDate'],
    [{ endDate: '2026-11-01' }, 'endDate'],
    [{ capacity: -1 }, 'capacity'],
    [{ capacity: 1.5 }, 'capacity'],
    [{ assignees: [...write.assignees, ...write.assignees] }, 'assignees'],
  ]) {
    const result = savePreviewCourse(storage, { write: { ...write, ...override } });
    assert.equal(result.status, 422);
    assert.equal(result.field, field);
  }
  const failed = savePreviewCourse(
    {
      ...storage,
      setItem() {
        throw new Error('저장 실패');
      },
    },
    { write },
  );
  assert.equal(failed.status, 500);
  assert.deepEqual(readPreviewCourses(storage), initial);
});

test('기간 변경 시 미완료 건만 재계산하고 배정 생략·교체와 버전 충돌을 구분한다', () => {
  const storage = mockStorage();
  const request = { businessId: 'business-1', courseId: 'course-1' };
  const changed = savePreviewCourse(storage, { ...request, patch: { version: 1, endDate: '2026-12-20' } });
  assert.equal(changed.status, 200);
  assert.equal(changed.recalculatedCount, 6);
  assert.equal(changed.preservedCompletedCount, 6);
  assert.equal(changed.course.externalKey, 'COURSE-26-01');
  assert.equal(changed.course.assignments.length, 1);
  const stale = savePreviewCourse(storage, { ...request, patch: { version: 1, assignees: [] } });
  assert.equal(stale.code, 'VERSION_CONFLICT');
  const cleared = savePreviewCourse(storage, { ...request, patch: { version: 2, assignees: [] } });
  assert.equal(cleared.recalculatedCount, 0);
  assert.equal(cleared.preservedCompletedCount, 6);
  assert.deepEqual(readPreviewCourses(storage).find((row) => row.id === 'course-1').assignmentGroups, []);
});
