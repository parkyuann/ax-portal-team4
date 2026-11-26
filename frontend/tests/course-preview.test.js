import assert from 'node:assert/strict';
import { test } from 'node:test';
import { coursePreviewUrl, readCourseListState, resolveCourse } from '../src/features/courses/preview/coursePreview.ts';

test('상세와 수정 진입 후 목록 주소에 검색, 필터, 페이지를 보존한다', () => {
  const list =
    'http://localhost/portal/workspace?view=courses&business=business-1&q=COURSE&orgUnitId=org-1&status=ONGOING&page=2';
  const detail = coursePreviewUrl(list, 'business-1', 'course-1');
  const edit = coursePreviewUrl(detail.href, 'business-1', 'course-1', true);
  assert.equal(edit.searchParams.get('mode'), 'edit');
  assert.equal(edit.searchParams.get('courseId'), 'course-1');
  const back = coursePreviewUrl(edit.href, 'business-1');
  assert.equal(back.href, list);
  assert.deepEqual(readCourseListState(back.searchParams), {
    query: 'COURSE',
    orgUnitId: 'org-1',
    status: 'ONGOING',
    page: 2,
  });
});

test('직접 접근 시 없는 과정과 범위 밖 과정을 구분하고 과정 데이터를 숨긴다', () => {
  const course = { id: 'course-1', name: '과정 1' };
  assert.deepEqual(resolveCourse([course], 'business-1', 'course-1'), { status: 200, course });
  assert.deepEqual(resolveCourse([course], 'business-1', 'course-missing'), { status: 404 });
  assert.deepEqual(resolveCourse([course], 'business-1', 'course-forbidden'), { status: 403 });
  assert.deepEqual(resolveCourse([course], 'business-2', 'course-1'), { status: 403 });
});
