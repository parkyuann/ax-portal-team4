import type { CourseListState } from '../features/courses/CourseList.tsx';

export function resolveCourse<T extends { id: string; businessId?: string }>(rows: T[], businessId: string, courseId: string) {
  if (courseId === 'course-forbidden') return { status: 403 } as const;
  const course = rows.find(row => row.id === courseId);
  if (!course) return { status: 404 } as const;
  if (businessId !== (course.businessId ?? 'business-1')) return { status: 403 } as const;
  return { status: 200, course } as const;
}

export function coursePreviewUrl(current: string, businessId: string, courseId?: string, edit = false) {
  const url = new URL(current);
  for (const key of ['resultState', 'saveState', 'detailState', 'taskSaveState']) url.searchParams.delete(key);
  url.searchParams.set('view', 'courses');
  url.searchParams.set('business', businessId);
  if (courseId) url.searchParams.set('courseId', courseId);
  else url.searchParams.delete('courseId');
  if (courseId && edit) url.searchParams.set('mode', 'edit');
  else url.searchParams.delete('mode');
  return url;
}

export function readCourseListState(params: URLSearchParams): CourseListState {
  const status = params.get('status');
  const page = Number(params.get('page'));
  const assignee = params.get('assignee');
  const year = params.get('year');
  return {
    query: (params.get('q') ?? '').slice(0, 200),
    orgUnitId: params.get('orgUnitId') ?? undefined,
    ...(assignee ? { assignee } : {}),
    ...(year && /^\d{4}$/.test(year) ? { year } : {}),
    status: status === 'ONGOING' || status === 'UPCOMING' || status === 'ENDED' ? status : undefined,
    page: Number.isSafeInteger(page) && page > 0 ? page : 1,
  };
}
