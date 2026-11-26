import { generateRegistrationTasks, type RegistrationTask } from '../courseRegistrationResult.ts';
import type { CourseTask } from './courseDetailTasks.ts';
import type { CourseDetailRecord } from './courseRecords.ts';
import {
  areas,
  organizations,
  users,
  type CourseFields,
  type CoursePatch,
  type CourseWrite,
  type CourseSaveResult,
  type CourseSaveSummary,
} from '../courseWrite.ts';
import { resolveCourse } from './coursePreview.ts';
import { courseLengthOf } from '../courseLength.ts';

export interface PreviewCourse extends CourseDetailRecord {
  businessId: string;
  version: number;
  assignments: CourseFields['assignees'];
  summary?: CourseSaveSummary;
  registrationTasks?: RegistrationTask[];
  oneOffTasks?: CourseTask[];
  templateTaskOverrides?: Record<string, CourseTask>;
  templateApplications?: {
    commandId: string;
    templateId: string;
    fromVersion: number;
    toVersion: number;
    appliedAt: string;
    changes: { before: CourseTask; after: CourseTask }[];
  }[];
}

export const seedCourses: PreviewCourse[] = Array.from({ length: 8 }, (_, index) => {
  const number = index + 1;
  const organization = (index % 2) + 1;
  const status = index < 3 ? 'ONGOING' : index < 6 ? 'UPCOMING' : 'ENDED';
  const assignees = index === 5 ? [] : [users[organization - 1].label];
  return {
    id: 'course-' + number,
    businessId: 'business-1',
    version: 1,
    name: '과정 ' + number,
    externalKey: 'COURSE-26-0' + number,
    orgUnitId: 'org-' + organization,
    orgUnitName: '조직 단위 ' + organization,
    startDate: status === 'UPCOMING' ? '2026-11-09' : '2026-09-01',
    endDate: status === 'ENDED' ? '2026-10-23' : '2026-12-04',
    assignees,
    status,
    completedTasks: status === 'ENDED' ? 12 : status === 'ONGOING' ? 6 : 0,
    totalTasks: 12,
    capacity: 30,
    lengthType: status === 'UPCOMING' ? 'SHORT' : 'LONG',
    assignments: assignees.length ? [{ areaId: 'area-1', userIds: ['user-' + organization] }] : [],
    assignmentGroups: assignees.length ? [{ areaName: '영역 1', names: assignees }] : [],
  };
});

const storageKey = 'itlab.course-preview.v1';
const previewDate = '2026-11-05';

export function readPreviewCourses(storage: Storage): PreviewCourse[] {
  const saved = storage.getItem(storageKey);
  return saved ? JSON.parse(saved) : seedCourses;
}

type SaveRequest = { write: CourseWrite } | { businessId: string; courseId: string; patch: CoursePatch };

function validate(fields: CourseWrite): CourseSaveResult | undefined {
  const invalid = (field: keyof CourseWrite, message: string) =>
    ({ status: 422, code: 'VALIDATION_ERROR', field, message }) as const;
  const validDate = (date: string) =>
    /^\d{4}-\d{2}-\d{2}$/.test(date) &&
    Number.isFinite(Date.parse(date)) &&
    new Date(date).toISOString().slice(0, 10) === date;

  if (!fields.name.trim()) return invalid('name', '과정명을 입력해 주세요.');
  if (!fields.externalKey.trim()) return invalid('externalKey', '외부 키를 입력해 주세요.');
  if (!validDate(fields.startDate)) return invalid('startDate', '올바른 시작일을 입력해 주세요.');
  if (!validDate(fields.endDate) || fields.startDate > fields.endDate)
    return invalid('endDate', '종료일은 시작일과 같거나 이후여야 합니다.');
  if (!Number.isSafeInteger(fields.capacity) || fields.capacity < 0)
    return invalid('capacity', '정원은 0 이상의 정수여야 합니다.');
  if (!organizations.some((org) => org.value === fields.orgUnitId))
    return invalid('orgUnitId', '조직 단위를 선택해 주세요.');
  const areaIds = new Set(fields.assignees.map((group) => group.areaId));
  if (
    areaIds.size !== fields.assignees.length ||
    fields.assignees.some(
      (group) =>
        !areas.some((area) => area.value === group.areaId) ||
        group.userIds.some((id) => !users.some((user) => user.value === id)),
    )
  )
    return invalid('assignees', '영역 또는 담당자 배정을 확인해 주세요.');
}

export function savePreviewCourse(storage: Storage, request: SaveRequest): CourseSaveResult {
  try {
    const rows = readPreviewCourses(storage);
    let previous: PreviewCourse | undefined;
    let fields: CourseWrite;
    if ('patch' in request) {
      const result = resolveCourse(rows, request.businessId, request.courseId);
      if (result.status === 403) return { status: 403, code: 'FORBIDDEN', message: '이 과정에 접근할 수 없습니다.' };
      if (result.status === 404) return { status: 404, code: 'NOT_FOUND', message: '과정을 찾을 수 없습니다.' };
      previous = result.course;
      const { patch } = request;
      if (previous.version !== patch.version)
        return {
          status: 409,
          code: 'VERSION_CONFLICT',
          message: '과정이 변경되었습니다. 상세에서 최신 정보를 확인해 주세요.',
        };
      fields = {
        businessId: previous.businessId,
        externalKey: previous.externalKey,
        name: patch.name ?? previous.name,
        startDate: patch.startDate ?? previous.startDate,
        endDate: patch.endDate ?? previous.endDate,
        capacity: patch.capacity ?? previous.capacity,
        orgUnitId: patch.orgUnitId ?? previous.orgUnitId,
        assignees: patch.assignees ?? previous.assignments,
      };
    } else {
      fields = request.write;
    }

    const validation = validate(fields);
    if (validation) return validation;
    // 실제 서버와 같이 길이 구분은 요청값을 무시하고 기간으로 정한다.
    const { assignees: assignments, ...info } = {
      ...fields,
      lengthType: courseLengthOf(fields.startDate, fields.endDate)!,
    };
    const externalKey = info.externalKey.trim();
    if (
      rows.some(
        (row) => row.id !== previous?.id && row.businessId === info.businessId && row.externalKey === externalKey,
      )
    )
      return {
        status: 409,
        code: 'EXTERNAL_KEY_EXISTS',
        field: 'externalKey',
        message: '이 사업에 이미 등록된 외부 키입니다.',
      };

    const assignmentGroups = assignments
      .filter((group) => group.userIds.length)
      .map((group) => ({
        areaName: areas.find((area) => area.value === group.areaId)!.label,
        names: users.filter((user) => group.userIds.includes(user.value)).map((user) => user.label),
      }));
    const completedTasks = previous?.completedTasks ?? 0;
    const registrationTasks = previous?.registrationTasks ?? (previous ? undefined : generateRegistrationTasks(fields));
    const totalTasks = previous?.totalTasks ?? registrationTasks!.length;
    const dateChanged = previous && (previous.startDate !== info.startDate || previous.endDate !== info.endDate);
    const summary: CourseSaveSummary = previous
      ? {
          recalculatedCount: dateChanged ? totalTasks - completedTasks : 0,
          preservedCompletedCount: completedTasks,
        }
      : { generatedTaskCount: totalTasks };

    const course: PreviewCourse = {
      ...info,
      externalKey,
      name: info.name.trim(),
      id: previous?.id ?? 'course-' + crypto.randomUUID(),
      version: (previous?.version ?? 0) + 1,
      orgUnitName: organizations.find((org) => org.value === info.orgUnitId)!.label,
      status: info.startDate > previewDate ? 'UPCOMING' : info.endDate < previewDate ? 'ENDED' : 'ONGOING',
      assignments,
      assignmentGroups,
      completedTasks,
      totalTasks,
      summary,
      registrationTasks,
      oneOffTasks: previous?.oneOffTasks,
      templateTaskOverrides: previous?.templateTaskOverrides,
      templateApplications: previous?.templateApplications,
      assignees: [...new Set(assignmentGroups.flatMap((group) => group.names))],
    };
    storage.setItem(
      storageKey,
      JSON.stringify(previous ? rows.map((row) => (row.id === course.id ? course : row)) : [course, ...rows]),
    );
    return 'generatedTaskCount' in summary ? { status: 201, course, ...summary } : { status: 200, course, ...summary };
  } catch {
    return { status: 500, code: 'INTERNAL_ERROR', message: '저장하지 못했습니다. 다시 시도해 주세요.' };
  }
}
