export interface AssigneeGroup {
  areaId: string;
  userIds: string[];
}

export interface CourseFields {
  name: string;
  startDate: string;
  endDate: string;
  capacity: number;
  /** 서버가 기간으로 정하므로 보내지 않는다(보내도 무시된다). */
  lengthType?: 'LONG' | 'SHORT';
  orgUnitId: string;
  assignees: AssigneeGroup[];
}

export type CourseWrite = CourseFields & { businessId: string; externalKey: string };
export type CoursePatch = Partial<CourseFields> & { version: number };

export type CourseSaveSummary =
  { generatedTaskCount: number } | { recalculatedCount: number; preservedCompletedCount: number };

export type CourseSaveError = {
  status: 403 | 404 | 409 | 422 | 500;
  code: 'FORBIDDEN' | 'NOT_FOUND' | 'EXTERNAL_KEY_EXISTS' | 'VERSION_CONFLICT' | 'VALIDATION_ERROR' | 'INTERNAL_ERROR';
  message: string;
  field?: keyof CourseWrite;
};

export type CourseSaveResult =
  | { status: 201; course: { id: string }; generatedTaskCount: number }
  | { status: 200; course: { id: string }; recalculatedCount: number; preservedCompletedCount: number }
  | CourseSaveError;

export const organizations = [1, 2].map((n) => ({ value: 'org-' + n, label: '조직 단위 ' + n }));
export const areas = [1, 2].map((n) => ({ value: 'area-' + n, label: '영역 ' + n }));
export const users = [1, 2, 3].map((n) => ({ value: 'user-' + n, label: '예시 담당자 ' + n }));
