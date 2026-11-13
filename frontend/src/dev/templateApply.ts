import { readPreviewCourses, type PreviewCourse } from './coursePreviewStore.ts';
import { courseTasks, type CourseTask } from './courseDetailTasks.ts';
import { calculatePreviewDeadline } from './courseRegistrationResult.ts';
import { isCompleted } from '../features/tasks/taskStatus.ts';
import { areas, users } from '../features/courses/courseWrite.ts';
import { compareTemplates, type TemplateRevision } from './templateVersions.ts';

export type ApplyPolicy = { statuses: PreviewCourse['status'][] };
export type TaskChange = { before: CourseTask; after: CourseTask };
export type ApplyTarget = {
  id: string; name: string; version: string; reason: string; changes: TaskChange[];
  excluded: { task: CourseTask; reason: string }[]; snapshot: string;
};
export type ApplyPlan = { businessId: string; before: TemplateRevision; after: TemplateRevision; targets: ApplyTarget[]; commandId: string; policy: ApplyPolicy };

export function inspectTemplateTargets(courses: PreviewCourse[], businessId: string, before: TemplateRevision, after: TemplateRevision, policy: ApplyPolicy): ApplyTarget[] {
  return courses.filter(course => course.businessId === businessId).map(course => {
    // 이전 W14 목업 데이터는 고정 생성 키로만 연결을 복원한다. 업무 이름으로 매칭하지 않는다.
    const tasks = courseTasks(course).filter(task => task.source === 'generated' &&
      ((course.registrationTasks?.find(record => record.id === task.id)?.templateId) ?? task.id.replace(/^generated-/, 'template-')) === before.id);
    const last = course.templateApplications?.filter(item => item.templateId === before.id).at(-1);
    const current = last?.toVersion ?? 1;
    let reason = !tasks.length ? '연결된 할 일 없음' : !policy.statuses.includes(course.status) ? (course.status === 'ENDED' ? '종료된 과정' : '개강 예정 과정')
      : current === after.version ? '이미 적용한 버전' : current !== before.version ? '기준 버전 불일치' : after.version <= before.version ? '상위 버전만 적용 가능'
      : !after.active ? '보관된 템플릿' : !compareTemplates(before, after).length ? '변경 없음'
      : before.base === 'CYCLE_END' || after.base === 'CYCLE_END' ? '월 반복 구조 변경은 별도 검토 필요' : '';
    const excluded: ApplyTarget['excluded'] = [];
    const changes: TaskChange[] = [];
    for (const task of tasks) {
      if (isCompleted(task)) { excluded.push({ task, reason: '완료·리더 확인 기록과 마감일 보존' }); continue; }
      if (reason) { excluded.push({ task, reason }); continue; }
      const baseDate = after.base === 'ALWAYS' ? null : after.base === 'END' ? course.endDate : course.startDate;
      const offset = after.base === 'ALWAYS' ? 0 : (course.lengthType === 'LONG' ? after.offsetLong : after.offsetShort) ?? after.offset;
      const deadline = baseDate ? calculatePreviewDeadline(baseDate, offset) : null;
      const assigneeName = users.filter(user => course.assignments.some(group => group.areaId === after.areaId && group.userIds.includes(user.value))).map(user => user.label).join(' · ') || '미배정';
      const updated: CourseTask = { ...task, templateVersion: `목업 v${after.version}`, title: after.name, stage: after.stage, area: areas.find(area => area.value === after.areaId)?.label ?? '미배정',
        assigneeName, needsReview: after.needsReview, documentId: after.documentId ?? null, baseDate, offset,
        rawDate: deadline?.rawDate ?? null, dueDate: deadline?.dueDate ?? null, shiftReason: deadline?.reason ?? '마감일 없음' };
      const different = (['title', 'stage', 'area', 'assigneeName', 'needsReview', 'documentId', 'baseDate', 'offset', 'rawDate', 'dueDate'] as const)
        .some(key => (task[key] ?? null) !== (updated[key] ?? null));
      if (different) changes.push({ before: task, after: updated });
      else excluded.push({ task, reason: '실제 할 일 변경 없음' });
    }
    if (!reason && !changes.length) reason = tasks.every(isCompleted) ? '완료된 할 일만 있음' : '변경 없음';
    return { id: course.id, name: course.name, version: `목업 v${current}`, reason, changes, excluded, snapshot: JSON.stringify(course) };
  });
}

export function createApplyPlan(storage: Storage, businessId: string, before: TemplateRevision, after: TemplateRevision, selectedIds: string[], policy: ApplyPolicy): ApplyPlan {
  if (before.id !== after.id || before.key !== after.key) throw new Error('같은 템플릿의 버전을 선택해 주세요.');
  const targets = inspectTemplateTargets(readPreviewCourses(storage), businessId, before, after, policy);
  const selected = [...new Set(selectedIds)].map(id => targets.find(target => target.id === id));
  if (!selected.length || selected.some(target => !target || target.reason || !target.changes.length)) throw new Error('적용 가능한 대상을 선택해 주세요.');
  return JSON.parse(JSON.stringify({ businessId, before, after, targets: selected, commandId: crypto.randomUUID(), policy }));
}

export function applyTemplatePlan(storage: Storage, plan: ApplyPlan) {
  const courses = readPreviewCourses(storage);
  const selectedIds = plan.targets.map(target => target.id);
  if (!plan.targets.length || new Set(selectedIds).size !== selectedIds.length) throw new Error('대상을 다시 선택해 주세요.');
  const receipts = courses.filter(course => course.businessId === plan.businessId && selectedIds.includes(course.id))
    .flatMap(course => course.templateApplications?.filter(item => item.commandId === plan.commandId) ?? []);
  if (receipts.length === plan.targets.length) {
    if (receipts.some(receipt => receipt.templateId !== plan.after.id || receipt.fromVersion !== plan.before.version || receipt.toVersion !== plan.after.version) ||
      JSON.stringify(receipts.flatMap(receipt => receipt.changes).sort((a, b) => a.before.course.localeCompare(b.before.course))) !==
      JSON.stringify(plan.targets.flatMap(target => target.changes).sort((a, b) => a.before.course.localeCompare(b.before.course))))
      throw new Error('이미 사용한 적용 요청입니다. 미리보기를 다시 확인해 주세요.');
    return receipts;
  }
  const fresh = inspectTemplateTargets(courses, plan.businessId, plan.before, plan.after, plan.policy);
  for (const target of plan.targets) {
    const current = fresh.find(row => row.id === target.id);
    if (!current || current.reason || current.snapshot !== target.snapshot || JSON.stringify(current.changes) !== JSON.stringify(target.changes))
      throw new Error('과정 또는 할 일이 변경되었습니다. 선택을 유지한 채 미리보기를 다시 확인해 주세요.');
  }
  const appliedAt = new Date().toISOString();
  const result: NonNullable<PreviewCourse['templateApplications']> = [];
  const updated = courses.map(course => {
    const target = plan.targets.find(item => item.id === course.id);
    if (!target || course.businessId !== plan.businessId) return course;
    const receipt = { commandId: plan.commandId, templateId: plan.after.id, fromVersion: plan.before.version, toVersion: plan.after.version, appliedAt, changes: target.changes };
    result.push(receipt);
    return { ...course, version: course.version + 1,
      templateTaskOverrides: { ...course.templateTaskOverrides, ...Object.fromEntries(target.changes.map(change => [change.after.id, change.after])) },
      templateApplications: [...(course.templateApplications ?? []), receipt] };
  });
  // 한 번의 저장으로 선택 과정 전체와 처리 기록을 함께 반영한다. 등록 당시 스냅샷은 유지한다.
  storage.setItem('itlab.course-preview.v1', JSON.stringify(updated));
  return result;
}
