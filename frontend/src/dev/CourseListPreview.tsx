import { CourseRegistrationResult } from '../features/courses/CourseRegistrationResult.tsx';
import { useEffect, useState } from 'react';
import { saveOneOffTask } from './courseDetailTasks.ts';
import { Alert, Card } from 'antd';
import { FeedbackState } from '../shared/design-system/index.ts';
import { CourseForm } from '../features/courses/CourseForm.tsx';
import { readPreviewCourses, savePreviewCourse } from './coursePreviewStore.ts';
import { CourseDetail } from '../features/courses/CourseDetail.tsx';
import { CourseList, type CourseListState } from '../features/courses/CourseList.tsx';
import { coursePreviewUrl, readCourseListState, resolveCourse } from './coursePreview.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';

export function CourseListPreview({ businessId }: { businessId: string }) {
  const { scenario, retry } = usePreviewLoadState('listState');
  const detail = usePreviewLoadState('detailState');
  const [, setRevision] = useState(0);
  const [detailLoading, setDetailLoading] = useState(true);
  const params = new URLSearchParams(location.search);
  const courseId = params.get('courseId');
  useEffect(() => { setDetailLoading(true); const timer = window.setTimeout(() => setDetailLoading(false), 400); return () => clearTimeout(timer); }, [courseId]);
  const href = (id?: string, edit?: boolean) => coursePreviewUrl(location.href, businessId, id, edit).href;

  function updateListState(state: CourseListState) {
    const url = coursePreviewUrl(location.href, businessId);
    for (const [key, value] of Object.entries({
      q: state.query, orgUnitId: state.orgUnitId, assignee: state.assignee, year: state.year, status: state.status, page: state.page > 1 ? String(state.page) : undefined,
    })) {
      if (value) url.searchParams.set(key, value);
      else url.searchParams.delete(key);
    }
    history.replaceState(history.state, '', url);
  }

  if (params.get('mode') === 'result' && courseId) {
    return <CourseRegistrationResult businessId={businessId} courseId={courseId} detailHref={href(courseId)} listHref={href()} />;
  }

  let rows;
  try { rows = readPreviewCourses(sessionStorage); }
  catch { return <FeedbackState state="error" title="과정 정보를 조회하지 못했습니다." onRetry={() => setRevision(value => value + 1)} />; }
  const result = courseId === null ? undefined : resolveCourse(rows, businessId, courseId);
  const creating = courseId === null && params.get('mode') === 'create';
  const editing = result?.status === 200 && params.get('mode') === 'edit';

  if (creating || editing) {
    const course = editing ? result.course : undefined;
    return <CourseForm listHref={href()} cancelHref={href(course?.id)}
      initial={course && {
        name: course.name, externalKey: course.externalKey, startDate: course.startDate, endDate: course.endDate,
        capacity: course.capacity, lengthType: course.lengthType, orgUnitId: course.orgUnitId,
        assignments: Object.fromEntries(course.assignments.map(group => [group.areaId, group.userIds])),
      }}
      onSave={async ({ externalKey, ...fields }) => {
        await new Promise(resolve => setTimeout(resolve, 400));
        if (params.get('saveState') === 'error') {
          return { status: 500, code: 'INTERNAL_ERROR', message: '저장하지 못했습니다. 다시 시도해 주세요.' };
        }
        const saved = savePreviewCourse(sessionStorage, course
          ? { businessId, courseId: course.id, patch: { ...fields, version: course.version } }
          : { write: { businessId, externalKey, ...fields } });
        if ('course' in saved) {
          const target = new URL(href(saved.course.id));
          if (!course) target.searchParams.set('mode', 'result');
          location.assign(target.href);
        }
        return saved;
      }} />;
  }

  if (result && courseId !== null) {
    const summary = result.status === 200 ? result.course.summary : undefined;
    return <div className="grid gap-4">
      {summary && <Alert type="success" showIcon title={'generatedTaskCount' in summary
        ? `과정 등록 완료 · 자동 생성 ${summary.generatedTaskCount}건`
        : `과정 수정 완료 · 마감 재계산 ${summary.recalculatedCount}건 · 완료 유지 ${summary.preservedCompletedCount}건`} />}
      <CourseDetail key={courseId} result={result} listHref={href()} editHref={href(courseId, true)}
        state={detailLoading ? 'loading' : detail.scenario} onRetry={detail.retry}
        onSave={async (input, requestId) => {
          await new Promise(resolve => setTimeout(resolve, 400));
          if (params.get('taskSaveState') === 'error') throw new Error('저장하지 못했습니다.');
          let updated;
          try { updated = saveOneOffTask(sessionStorage, businessId, courseId, input, requestId); }
          catch { throw new Error('저장하지 못했습니다. 입력 내용을 확인해 주세요.'); }
          setRevision(value => value + 1);
          return updated;
        }} />
    </div>;
  }

  return <div className="grid gap-4">
    <CourseList rows={rows.filter(row => row.businessId === businessId)} state={scenario} onRetry={retry}
      initialState={readCourseListState(params)} onListStateChange={updateListState} detailHref={href} />
    <div className="grid gap-4 min-[1051px]:grid-cols-2">
      <Card title="단건 등록"><p className="ds-muted">과정명·기간·외부 키를 입력하고 영역별 담당자를 지정합니다.</p></Card>
      <Card title="CSV 일괄 가져오기"><p className="ds-muted">추가·변경·오류 건수와 행별 검증 내역을 먼저 확인합니다.</p></Card>
    </div>
  </div>;
}
