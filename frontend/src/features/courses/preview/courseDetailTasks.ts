import { calculatePreviewDeadline, generateRegistrationTasks } from '../courseRegistrationResult.ts';
import { readPreviewCourses, type PreviewCourse } from './coursePreviewStore.ts';
import { areas, users } from '../courseWrite.ts';
import type { Task } from '../../tasks/types.ts';

export const courseStages = ['단계 1', '단계 2', '단계 3'];
export type CourseTask = Task & { stage: string; source: 'generated' | 'one-off'; templateVersion?: string };
export type OneOffInput = {
  title: string;
  stage: string;
  assigneeId: string;
  dueDate: string;
  needsReview: boolean;
  memo: string;
};

export function courseTasks(course: PreviewCourse): CourseTask[] {
  const generated = course.registrationTasks ?? generateRegistrationTasks({ ...course, assignees: course.assignments });
  return [
    ...generated.map((task, index): CourseTask => ({
      ...(course.templateTaskOverrides?.[task.id] ?? {
        id: task.id,
        title: task.title,
        course: course.name,
        templateVersion: task.templateVersion,
        area: areas.find((area) => area.value === task.areaId)?.label ?? '미배정',
        stage: courseStages[index < 4 ? 0 : index < 8 ? 1 : 2],
        source: 'generated',
        status: index < course.completedTasks ? '완료 · 승인' : '진행 중',
        tone: index < course.completedTasks ? 'success' : 'info',
        assigneeName: task.assignees.join(' · ') || '미배정',
        baseDate: task.baseDate,
        offset: task.offset,
        rawDate: task.rawDate,
        dueDate: task.dueDate,
        shiftReason: task.reason,
      }),
      course: course.name,
    })),
    ...(course.oneOffTasks ?? []),
  ];
}

export function saveOneOffTask(
  storage: Storage,
  businessId: string,
  courseId: string,
  input: OneOffInput,
  requestId: string,
): PreviewCourse {
  const rows = readPreviewCourses(storage);
  const course = rows.find((row) => row.id === courseId);
  if (!course || course.businessId !== businessId) throw new Error('과정에 접근할 수 없습니다.');
  if (course.oneOffTasks?.some((task) => task.id === requestId)) return course;
  const assignee = users.find((user) => user.value === input.assigneeId);
  const validDate =
    /^\d{4}-\d{2}-\d{2}$/.test(input.dueDate) &&
    Number.isFinite(Date.parse(input.dueDate)) &&
    new Date(input.dueDate).toISOString().slice(0, 10) === input.dueDate;
  if (!input.title.trim() || !courseStages.includes(input.stage) || !assignee || !validDate)
    throw new Error('필수 입력값을 확인해 주세요.');
  const deadline = calculatePreviewDeadline(input.dueDate, 0);
  const task: CourseTask = {
    id: requestId,
    title: input.title.trim(),
    course: course.name,
    stage: input.stage,
    source: 'one-off',
    area: '과정 한정',
    assigneeName: assignee.label,
    needsReview: input.needsReview,
    description: input.memo,
    status: '진행 중',
    tone: 'info',
    baseDate: input.dueDate,
    offset: 0,
    rawDate: deadline.rawDate,
    dueDate: deadline.dueDate,
    shiftReason: deadline.reason,
  };
  const updated = {
    ...course,
    version: course.version + 1,
    totalTasks: course.totalTasks + 1,
    oneOffTasks: [...(course.oneOffTasks ?? []), task],
  };
  storage.setItem('itlab.course-preview.v1', JSON.stringify(rows.map((row) => (row.id === course.id ? updated : row))));
  return updated;
}
