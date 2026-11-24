import { http, HttpResponse, passthrough } from 'msw';
import type { CompletionLog, TaskDetail } from '../features/leader/leaderApi.ts';
import { koreaDate } from '../features/tasks/taskOverview.ts';
import { compareTaskDueDates } from '../features/tasks/taskDates.ts';

import { assigneeDate, assigneeDemoData, assigneeDemoDocuments } from './fixtures/assigneeDemo.ts';

const error = (status: number, code: string, message: string) => HttpResponse.json({ error: { code, message } }, { status });

export function assigneeHandlers(api: string, businessId: string) {
  const today = koreaDate();
  const demo = assigneeDemoData(today);
  const documents = assigneeDemoDocuments(businessId, today);
  const tasks = new Map<string, TaskDetail>();
  const scenarios = [
    { key: 'today', course: 0, days: 0 },
    { key: 'reviewed', course: 0, days: -1 },
    { key: 'conflict', course: 0, days: null },
    { key: 'forbidden', course: 1, days: null },
    { key: 'server-error', course: 2, days: null },
    { key: '출결 확인', course: 1, days: 0 },
    { key: '장비 점검', course: 2, days: 0 },
    { key: '운영 보고서 제출', course: 1, days: -3 },
    { key: '실습 환경 확인', course: 2, days: 4 },
    { key: '강의실 예약', course: 2, days: -5, done: true },
    { key: '교육생 안내 발송', course: 1, days: -4, done: true },
    { key: '수료 자료 검토', course: 0, days: 7, done: true },
    { key: '월간 운영 점검', course: 2, days: 9 },
  ];
  for (const { key: scenario, course, days, done } of scenarios) {
    const { id: courseId, name: courseName } = demo.courses[course];
    const dueDate = days === null ? null : assigneeDate(today, days);
    const id = 'msw-task-' + scenario;
    const reviewed = scenario === 'reviewed';
    const completed = reviewed || Boolean(done);
    const time = new Date().toISOString();
    const title = '검증용 업무 · ' + scenario;
    const actions: CompletionLog['action'][] = reviewed ? ['COMPLETE', 'REVIEW'] : completed ? ['COMPLETE'] : [];
    const logs: CompletionLog[] = actions.map(action => ({
      id: id + action, taskId: id, courseId, taskTitle: title, action,
      actor: { id: 'msw-actor', name: '검증 계정' }, createdAt: time, memo: null, rawDate: dueDate, dueDate,
      reviewedAt: action === 'REVIEW' ? time : null,
    }));
    tasks.set(id, { logs, task: {
      id, businessId, courseId, courseName, title, templateId: 'msw-template', templateName: title,
      areaId: demo.areas[0].id, assigneeIds: [], cycleNo: 1, cycleStart: null, cycleEnd: null,
      baseDate: dueDate, offset: 0, rawDate: scenario === 'today' ? assigneeDate(today, 1) : dueDate, dueDate,
      shiftReasons: scenario === 'today' ? ['휴무일로 직전 영업일 적용'] : [], status: completed ? 'DONE' : 'TODO', deadlineState: days === null ? 'NO_DUE' : days < 0 && !completed ? 'OVERDUE' : 'NORMAL',
      needsReview: true, completedBy: completed ? 'msw-actor' : null, completedAt: completed ? time : null,
      reviewedBy: reviewed ? 'msw-actor' : null, reviewedAt: reviewed ? time : null,
      documentId: documents[course].document.id, version: 1, updatedAt: time,
      permissions: { canComplete: !completed, canCancel: completed, canReview: false },
    } });
  }

  return [
    http.get(api + '/home/assignee', ({ request }) => {
      if (new URL(request.url).searchParams.get('businessId') !== businessId) return;
      const rows = [...tasks.values()].map(({ task }) => task);
      const dueSoonUntil = assigneeDate(today, 3);
      const within7Days = assigneeDate(today, 7);
      const pending = rows.filter(task => task.status === 'TODO');
      const counts = {
        overdue: pending.filter(task => task.deadlineState === 'OVERDUE').length,
        dueSoon: pending.filter(task => task.dueDate && task.dueDate >= today && task.dueDate <= dueSoonUntil).length,
        dueWithin7Days: pending.filter(task => task.dueDate && task.dueDate > dueSoonUntil && task.dueDate <= within7Days).length,
        noDue: rows.filter(task => task.dueDate === null).length,
      };
      const courses = demo.courses.map(({ id, name }) => {
        const dated = rows.filter(task => task.courseId === id && task.dueDate !== null);
        return { id, name, total: dated.length, done: dated.filter(task => task.status === 'DONE').length,
          overdue: dated.filter(task => task.deadlineState === 'OVERDUE').length };
      }).sort((a, b) => b.overdue - a.overdue || a.name.localeCompare(b.name));
      return HttpResponse.json({ counts, courses });
    }),
    http.get(api + '/dev/assignee-demo', ({ request }) => {
      if (new URL(request.url).searchParams.get('businessId') === businessId) return HttpResponse.json(demo);
    }),
    http.get(api + '/courses/:courseId', ({ params }) => {
      const course = demo.courses.find(item => item.id === params.courseId);
      return course ? HttpResponse.json({ ...course, businessId }) : passthrough();
    }),
    http.get(api + '/courses/:courseId/tasks', ({ params, request }) => {
      if (!demo.courses.some(item => item.id === params.courseId)) return passthrough();
      const query = new URL(request.url).searchParams;
      const page = Number(query.get('page') ?? 1);
      const size = Number(query.get('size') ?? 20);
      const rows = [...tasks.values()].map(({ task }) => task).filter(task => task.courseId === params.courseId)
        .sort((a, b) => compareTaskDueDates(a, b, true));
      return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
        totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
    }),
    http.get(api + '/documents', ({ request }) => {
      const query = new URL(request.url).searchParams;
      if (query.get('businessId') !== businessId) return;
      const q = query.get('q')?.trim().toLowerCase() ?? '';
      const page = Number(query.get('page') ?? 1);
      const size = Number(query.get('size') ?? 6);
      const rows = documents.map(row => row.document).filter(doc => doc.title.toLowerCase().includes(q));
      return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
        totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
    }),
    http.get(api + '/documents/:documentId', ({ params }) => {
      const row = documents.find(({ document }) => document.id === params.documentId);
      if (row) return HttpResponse.json(row.document);
    }),
    http.get(api + '/documents/:documentId/file', ({ params }) => {
      const row = documents.find(({ document }) => document.id === params.documentId);
      if (row) return new HttpResponse(row.pdf, { headers: { 'Content-Type': 'application/pdf' } });
    }),
    http.get(api + '/tasks/my', ({ request }) => {
      const query = new URL(request.url).searchParams;
      if (query.get('businessId') !== businessId) return;
      const page = Number(query.get('page') ?? 1);
      const size = Number(query.get('size') ?? 20);
      const status = query.get('status');
      const courseId = query.get('courseId');
      const deadlineState = query.get('deadlineState');
      const keyword = query.get('q')?.trim().toLowerCase() ?? '';
      const from = query.get('from');
      const to = query.get('to');
      const rows = [...tasks.values()].map(({ task }) => task).filter(task =>
        (!status || task.status === status) &&
        (!courseId || task.courseId === courseId) &&
        (!deadlineState || task.deadlineState === deadlineState) &&
        task.title.toLowerCase().includes(keyword) &&
        (!from || (task.dueDate !== null && task.dueDate >= from)) &&
        (!to || (task.dueDate !== null && task.dueDate <= to)));
      rows.sort((a, b) => compareTaskDueDates(a, b, true));
      return HttpResponse.json({ items: rows.slice((page - 1) * size, page * size), page, size,
        totalElements: rows.length, totalPages: Math.ceil(rows.length / size) });
    }),
    http.get(api + '/tasks/:taskId', ({ params }) => {
      const row = tasks.get(String(params.taskId));
      return row ? HttpResponse.json(row) : passthrough();
    }),
    http.post(api + '/tasks/:taskId/:action', async ({ params, request }) => {
      const row = tasks.get(String(params.taskId));
      const action = params.action;
      if (!row || (action !== 'complete' && action !== 'cancel')) return passthrough();
      const body = await request.json() as { version?: number; memo?: string };
      const memo = body.memo?.trim() ?? '';
      const done = action === 'complete';
      if (!request.headers.get('X-CSRF-Token') || row.task.id.endsWith('forbidden')) return error(403, 'FORBIDDEN', '처리 권한이 없습니다.');
      if (row.task.id.endsWith('server-error')) return error(500, 'INTERNAL_ERROR', '업무를 저장하지 못했습니다.');
      if (row.task.id.endsWith('conflict') && row.task.version === 1) row.task.version += 1;
      if (body.version !== row.task.version) return error(409, 'VERSION_CONFLICT', '업무가 변경되었습니다.');
      if (done === (row.task.status === 'DONE')) return error(409, 'INVALID_TASK_STATE', '업무 상태가 변경되었습니다.');
      if ((!done && !memo) || memo.length > 1000) return error(422, 'VALIDATION_ERROR', '메모를 확인해 주세요.');

      const time = new Date().toISOString();
      const { dueDate } = row.task;
      const deadlineState = dueDate === null ? 'NO_DUE' : !done && dueDate < today ? 'OVERDUE' : 'NORMAL';
      row.task = { ...row.task, deadlineState, status: done ? 'DONE' : 'TODO', version: row.task.version + 1, updatedAt: time,
        reviewedBy: null, reviewedAt: null, completedAt: done ? time : null, completedBy: done ? 'msw-actor' : null,
        permissions: { canComplete: !done, canCancel: done, canReview: false } };
      row.logs.push({
        id: row.task.id + '-' + row.task.version, taskId: row.task.id, courseId: row.task.courseId, taskTitle: row.task.title,
        action: done ? 'COMPLETE' : 'CANCEL', actor: { id: 'msw-actor', name: '검증 계정' }, createdAt: time,
        memo: memo || null, rawDate: row.task.rawDate, dueDate: row.task.dueDate, reviewedAt: null,
      });
      return HttpResponse.json(row.task);
    }),
  ];
}
