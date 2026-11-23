import type { Task } from '../features/tasks/types.ts';
import type { LeaderDataSource, ReviewRow } from '../features/leader/leaderData.ts';
import type { Page, UserDto } from '../features/leader/leaderApi.ts';
import { ApiError } from '../features/auth/authApi.ts';
import { isCompleted } from './taskTransitions.ts';
import { leaderDocumentSeeds, leaderDocumentPresentation } from './leaderDocumentSeeds.ts';

function pageOf<T>(items: T[], page: number): Page<T> { return { items: items.slice((page - 1) * 6, page * 6), page, size: 6, totalElements: items.length, totalPages: Math.ceil(items.length / 6) }; }
// Preview-only in-memory store. No server response or production fallback is fabricated here.
export function mockLeaderData(getTasks: () => Task[], review: (task: Task) => void | 'already-reviewed', businessId = 'business-1'): LeaderDataSource {
  let users: UserDto[] = businessId !== 'business-1' ? [] : Array.from({ length: 9 }, (_, i) => ({ id: `leader-preview-user-${i}`, name: `예시 사용자 ${i + 1}`, email: `member${i + 1}@example.com`,
    status: i < 3 ? 'PENDING' : 'ACTIVE', orgUnitId: 'org-1', areaIds: [`area-${i % 2 + 1}`], version: 1,
    roles: i < 3 ? [] : [{ id: `role-${i}`, role: i === 5 ? 'VIEWER' : 'ASSIGNEE', scopeType: 'ORG_UNIT', scopeId: 'org-1', businessId: 'business-1' }] }));
  const find = (id: string) => { const user = users.find(u => u.id === id); if (!user) throw new ApiError(404, 'NOT_FOUND', '사용자를 찾을 수 없습니다.'); return user; };
  const check = (id: string, version: number) => { const user = find(id); if (user.version !== version || user.status !== 'PENDING') throw new ApiError(409, 'VERSION_CONFLICT', '처리 상태가 변경되었습니다. 다시 조회해 주세요.'); return user; };
  return {
    defaultScope: { orgUnitId: 'org-1', areaId: 'area-1' },
    presentation: {
      documents: leaderDocumentPresentation,
      workStatus: '근무 중',
      announcement: { title: '11월 업무 안내', publisher: '조직 단위 1', period: '10. 28. ~ 11. 30.', body: '예시 공지입니다. 담당 과정의 마감일과 제출 현황을 확인해 주세요.' },
      notifications: [{ id: 'notice-1', title: '11월 업무 안내가 등록되었습니다.' }, { id: 'notice-2', title: '담당 과정의 제출 현황을 확인해 주세요.' }, { id: 'notice-3', title: '확인 대기 중인 업무가 있습니다.' }],
      applicationDates: Object.fromEntries([0, 1, 2].map(index => [`leader-preview-user-${index}`, `11. 17. 09:${20 - index * 5}`])),
    },
    async documents(query, page) { return pageOf((businessId === 'business-1' ? leaderDocumentSeeds : []).filter(doc => doc.title.toLowerCase().includes(query.trim().toLowerCase())), page); },
    async document(id) { const doc = leaderDocumentSeeds.find(item => item.id === id); if (!doc) throw new ApiError(404, 'NOT_FOUND', '문서를 찾을 수 없습니다.'); return doc; },
    async documentFile() { throw new Error('예시 문서는 화면 검수용이며 PDF 원본 파일은 연결되지 않았습니다.'); },
    async courseTasks(id, page) { return pageOf(getTasks().filter(task => task.course === id), page); },
    async labels() { return { organizations: [{ id: 'org-1', name: '조직 단위 1' }], areas: [{ id: 'area-1', name: '영역 1' }, { id: 'area-2', name: '영역 2' }] }; },
    mode: 'mock', async home(_signal, filters = {}) {
      const tasks = getTasks().filter(task => !filters.areaId || task.area === filters.areaId.replace('area-', '영역 ')); const done = tasks.filter(isCompleted); const courses = [...new Set(tasks.map(t => t.course))];
      return { counts: { total: tasks.length, done: done.length, overdue: tasks.filter(t => !isCompleted(t) && t.overdue).length, dueSoon: 0, awaitingReview: tasks.filter(t => t.status === '승인 대기').length },
        courseProgress: courses.map(name => { const rows = tasks.filter(t => t.course === name); const complete = rows.filter(isCompleted).length; return { courseId: name, courseName: name, total: rows.length, done: complete, awaitingReview: rows.filter(t => t.status === '승인 대기').length, progressRate: rows.length ? complete / rows.length : 0 }; }), hasMore: false, weeklyOverdue: [] };
    },
    async reviews(tab, page) {
      const rows: ReviewRow[] = getTasks().flatMap(task => {
        const latest = task.logs?.filter(log => log.action === 'COMPLETE').sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))[0];
        return (task.logs ?? []).filter(log => tab === 'ALL' || (tab === 'CANCEL' ? log.action === 'CANCEL' : log.action === 'COMPLETE' && (tab === 'PENDING' ? task.status === '승인 대기' && log.id === latest?.id : Boolean(log.reviewedAt)))).map(log => ({ log: { ...log, taskId: task.id, courseId: task.course, taskTitle: task.title }, task, version: task.logs?.length ?? 1 }));
      });
      return pageOf(rows.sort((a, b) => Date.parse(b.log.createdAt) - Date.parse(a.log.createdAt)), page);
    },
    async detail(id) { const task = getTasks().find(t => t.id === id); if (!task) throw new Error('업무를 찾을 수 없습니다.'); return { task, version: task.logs?.length ?? 1 }; },
    async review(id, version) { const task = getTasks().find(t => t.id === id); if (!task || (task.logs?.length ?? 1) !== version) throw new ApiError(409, 'VERSION_CONFLICT', '업무가 변경되었습니다. 다시 검토해 주세요.'); if (review(task) === 'already-reviewed') throw new ApiError(409, 'ALREADY_REVIEWED', '다른 리더가 이미 확인했습니다.'); },
    async users(pending, q, page, _signal, filters = {}) { return pageOf(users.filter(u => u.status === (pending ? 'PENDING' : 'ACTIVE') && `${u.name} ${u.email}`.toLowerCase().includes(q.trim().toLowerCase()) && (!filters.orgUnitId || u.orgUnitId === filters.orgUnitId) && (!filters.areaId || u.areaIds.includes(filters.areaId))), page); },
    async user(id) { return find(id); },
    async approve(id, body) { const user = check(id, body.version); users = users.map(u => u.id === id ? { ...user, status: 'ACTIVE', version: user.version + 1, roles: body.roles.map((role, i) => ({ ...role, id: `approved-${id}-${i}`, businessId: 'business-1' })) } : u); },
    async reject(id, reason, version) { if (!reason.trim() || reason.length > 2000) throw new Error('거절 사유를 1~2000자로 입력해 주세요.'); const user = check(id, version); users = users.map(u => u.id === id ? { ...user, status: 'REJECTED', version: user.version + 1 } : u); },
  };
}
