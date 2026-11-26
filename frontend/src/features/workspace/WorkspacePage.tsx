import { accountMenuSeeds } from '../../dev/accountMenuSeeds.ts';
import { AdminTaskReviews } from '../leader/AdminTaskReviews.tsx';
import { leaderPreviewTasks } from '../../dev/leaderPreviewSeeds.ts';
import { LeaderWorkspace } from '../leader/LeaderWorkspace.tsx';
import { apiLeaderData } from '../leader/leaderData.ts';
import { mockLeaderData } from '../../dev/leaderMockData.ts';
import { assigneeHomeSeed, assigneeTodayTasks } from '../../dev/assigneeHomeSeeds.ts';
import { roleAssignmentLabel } from '../auth/roleLabels.ts';
import type { AuthContext } from '../auth/types.ts';
import { activeRole, rolesForBusiness } from '../auth/authApi.ts';
import { ReportLayout } from '../../dev/ReportLayout.tsx';
import { AdminChatbotLayout } from '../../dev/AdminChatbotLayout.tsx';
import { QuestionStatisticsPreview } from '../../dev/QuestionStatisticsPreview.tsx';
import { AdminKnowledge } from '../knowledge/AdminKnowledge.tsx';
import { AdminQuestionLogs } from '../knowledge/AdminQuestionLogs.tsx';
import { QuestionStatistics } from '../knowledge/QuestionStatistics.tsx';
import { AuditLogsPreview } from '../../dev/AuditLogsPreview.tsx';
import { ComplianceReportPreview } from '../../dev/ComplianceReportPreview.tsx';
import { WorkspaceSettings } from './WorkspaceSettings.tsx';
import { EnvironmentPreview } from '../../dev/EnvironmentPreview.tsx';
import type { Task, TaskAction, TaskEvent } from '../tasks/types.ts';
import { useEffect, useMemo, useRef, useState } from 'react';
import { App, Button, Card } from 'antd';
import { LeaderDocuments } from '../leader/LeaderDocuments.tsx';
import { leaderDocumentApi } from '../leader/leaderDocuments.ts';
import { AssigneeWorkspace } from '../assignee/AssigneeWorkspace.tsx';
import { AssigneeHome } from '../assignee/AssigneeHome.tsx';
import { presentTask } from '../tasks/taskOverview.ts';
import { useTaskToday } from '../tasks/useTaskToday.ts';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { WorkspaceLayout } from '../../shared/layout/WorkspaceLayout.tsx';

import { AdminCourseCsv } from '../../dev/AdminCourseCsv.tsx';
import { AdminCourses } from '../../dev/AdminCourses.tsx';
import { AdminDocuments } from '../../dev/AdminDocuments.tsx';
import { AdminUsers } from '../../dev/AdminUsers.tsx';
import { AdminUsersPreview } from '../../dev/AdminUsersPreview.tsx';
import { TemplatePreview } from '../../dev/TemplatePreview.tsx';
import { AdminHomePreview } from '../../dev/AdminHomePreview.tsx';
import { coursePreviewUrl } from '../../dev/coursePreview.ts';
import { CsvImportPreview } from '../../dev/CsvImportPreview.tsx';
import { CourseListPreview } from '../../dev/CourseListPreview.tsx';
import { TaskListPreview } from '../../dev/TaskListPreview.tsx';
import { transitionTask } from '../../dev/taskTransitions.ts';

type BusinessId = 'business-1' | 'business-2';

const priorityTasks: Record<BusinessId, Task[]> = {
  'business-1': [
    { id: 'report', title: '업무 1', course: '과정 1', area: '영역 1', dueDate: '2026-10-29', status: '마감 지남 · 1일 경과', overdue: true },
    { id: 'attendance', title: '업무 2', course: '과정 2', area: '영역 1', dueDate: '2026-10-30', status: '오늘 마감 · 영업일 당김', shiftReason: '주말(토요일)로 직전 영업일로 1일 당김', baseDate: '2026-10-01', offset: 30, rawDate: '2026-10-31', assigneeName: '예시 사용자 · 조직 단위 1' },
  ],
  'business-2': [
    { id: 'roster', title: '업무 3', course: '과정 1', area: '영역 1', dueDate: '2026-10-30', status: '오늘 마감' },
    { id: 'materials', title: '업무 4', course: '과정 2', area: '영역 1', dueDate: '2026-10-30', status: '오늘 마감' },
  ],
};

const sharedSubmission: Task = {
  id: 'shared-submission', title: '공개 조직 업무 1', course: '과정 1', area: '영역 1',
  dueDate: '2026-11-03', status: '승인 대기', tone: 'warning', needsReview: true,
  permissions: { canReview: false, canComplete: false, canCancel: false },
  logs: [{ id: 'shared-submission-complete', action: 'COMPLETE', actor: { id: 'user-2', name: '예시 제출자' },
    createdAt: '2026-10-30T00:10:00Z', memo: '처리 내역을 확인했습니다.', rawDate: '2026-11-03', dueDate: '2026-11-03', reviewedAt: null }],
};

const additionalCourseTasks: Task[] = [
  { id: 'always-task', title: '상시 업무 1', course: '과정 1', area: '영역 1', dueDate: null, rawDate: null, baseDate: null, offset: 0, status: '진행 중', tone: 'info' },
  { id: 'final-report', title: '업무 5', course: '과정 3', area: '영역 1',
    baseDate: '2026-11-05', offset: 1, rawDate: '2026-11-06', dueDate: '2026-11-06', status: '진행 중',
    scheduleChange: { previousDueDate: '2026-11-05', latestDeadline: { baseDate: '2026-11-05', rawDate: '2026-11-06', dueDate: '2026-11-06' } },
  },
  { id: 'settlement', title: '업무 6', course: '과정 3', area: '영역 1',
    baseDate: '2026-11-04', offset: -2, rawDate: '2026-11-02', dueDate: '2026-11-02', status: '승인 대기', tone: 'warning', delegate: '예시 담당자',
    scheduleChange: { previousDueDate: '2026-11-02', latestDeadline: { baseDate: '2026-11-05', rawDate: '2026-11-03', dueDate: '2026-11-03' } },
    logs: [{ id: 'settlement-complete', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-30T00:20:00Z', memo: '업무 내용을 확인했습니다.', rawDate: '2026-11-02', dueDate: '2026-11-02', reviewedAt: null }],
  },
  { id: 'graduates', title: '업무 7', course: '과정 1', area: '영역 2', dueDate: '2026-11-04', status: '마감 임박', tone: 'warning' },
  { id: 'survey', title: '업무 8', course: '과정 2', area: '영역 2', dueDate: '2026-10-28', status: '완료 · 승인', tone: 'success', logs: [
    { id: 'survey-review', action: 'REVIEW', actor: { id: 'leader-1', name: '예시 리더' }, createdAt: '2026-10-28T07:00:00Z', memo: null, rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
    { id: 'survey-complete-2', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T06:00:00Z', memo: '누락 항목을 보완했습니다.\n최종 내용을 확인했습니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: '2026-10-28T07:00:00Z' },
    { id: 'survey-cancel', action: 'CANCEL', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T05:30:00Z', memo: '누락 항목 확인을 위해 완료를 취소합니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
    { id: 'survey-complete-1', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T05:00:00Z', memo: '1차 확인을 마쳤습니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
  ] },
];

const homeMenus = {
  assignee: [{ key: 'home', label: '담당자 홈' }, { key: 'tasks', label: '내 할 일' }, { key: 'completed', label: '완료한 할 일' }],
  leader: [{ key: 'home', label: '리더 홈' }, { key: 'review', label: '완료 확인' }, { key: 'members', label: '팀 구성원' }, { key: 'leader-approvals', label: '가입 승인' }],
  admin: [{ key: 'home', label: '관리자 홈' }, { key: 'approvals', label: '가입 승인 대기' }, { key: 'users', label: '사용자 권한' }, { key: 'courses', label: '과정 관리' }, { key: 'templates', label: '할 일 템플릿 관리' }, { key: 'environment', label: '환경 설정' }, { key: 'compliance', label: '이행 현황' }, { key: 'audit', label: '감사 로그' }, { key: 'reports', label: '리포트' }, { key: 'chatbot', label: '챗봇 관리' }, { key: 'statistics', label: '챗봇 질문 통계' }, { key: 'question-logs', label: '답 없음 질문 처리' }, { key: 'knowledge', label: '지식 관리' }, { key: 'guidelines', label: '가이드라인 문서 목록' }],
};
const adminViews = ['admin', 'courses', 'templates', 'users', 'approvals', 'csv-import', 'task-review', 'environment', 'compliance', 'audit', 'statistics', 'question-logs', 'knowledge', 'guidelines', 'reports', 'chatbot'];
const sectionLabels = { home: '홈', organization: '사용자', tasks: '업무', documents: '문서', settings: '설정' };
const otherMenus = {
  tasks: [{ key: 'tasks', label: '과정별 할 일' }],
  organization: [{ key: 'members', label: '구성원' }],
  documents: [{ key: 'documents', label: '문서 목록' }],
  settings: [{ key: 'preferences', label: '환경 설정' }],
};

export function resolveChatScreen(role: keyof typeof homeMenus, path: string) {
  const key = path.slice(1).replace(/\/$/, '');
  if (key === 'documents') return role === 'admin' ? 'guidelines' : 'documents';
  if (role === 'assignee' && key === 'my-tasks') return 'tasks';
  if (role === 'leader' && key === 'tasks') return 'review';
  if (role === 'leader' && key === 'organization') return 'members';
  return homeMenus[role].find(item => item.key === key)?.key;
}

// 인증 경로는 서버 컨텍스트를 사용한다. 업무 데이터는 API 연동 전 예시 데이터다.
export default function WorkspacePage({ session, busy, onContextChange, onLogout }: {
  session?: AuthContext; busy?: boolean;
  onContextChange?: (businessId: string, roleAssignmentId: string | null) => void;
  onLogout?: () => void;
} = {}) {
  const { message } = App.useApp();
  const [businessId, setBusinessId] = useState<BusinessId>(() => new URLSearchParams(location.search).get('business') === 'business-2' ? 'business-2' : 'business-1');
  const [initialView] = useState(() => new URLSearchParams(location.search).get('view'));
  const [initialReviewCourseId] = useState(() => {
    const params = new URLSearchParams(location.search);
    return !params.has('business') || params.get('business') === session?.activeBusinessId ? params.get('courseId') ?? '' : '';
  });
  const [previewRoleId, setRoleId] = useState<keyof typeof homeMenus>(() => adminViews.includes(initialView ?? '') ? 'admin' : ['leader', 'review', 'members', 'leader-approvals', 'documents'].includes(initialView ?? '') ? 'leader' : 'assignee');
  const serverRole = session ? activeRole(session) : undefined;
  const roleId: keyof typeof homeMenus = session ? serverRole?.role === 'ADMIN' ? 'admin' : serverRole?.role === 'LEADER' ? 'leader' : 'assignee' : previewRoleId;
  const [section, setSection] = useState<keyof typeof sectionLabels>(() => roleId !== 'admin' && initialView === 'preferences' ? 'settings' : roleId === 'leader' ? initialView === 'documents' ? 'documents' : initialView === 'review' ? 'tasks' : ['members', 'leader-approvals'].includes(initialView ?? '') ? 'organization' : 'home' : 'home');
  const [menu, setMenu] = useState(() => {
    if (roleId !== 'admin' && initialView === 'preferences') return 'preferences';
    const allowed = roleId === 'leader' ? ['review', 'members', 'leader-approvals', 'documents'] : roleId === 'admin' ? adminViews.slice(1) : ['tasks', 'completed'];
    return allowed.includes(initialView ?? '') ? initialView! : 'home';
  });
  const [taskChanges, setTaskChanges] = useState<Record<string, Task>>({});
  const changesRef = useRef(taskChanges);
  const today = useTaskToday();
  const tasks = priorityTasks[businessId];
  const courseTasks: Task[] = [...tasks.map<Task>(task => ({ ...task, status: task.overdue ? '마감 지남' : '오늘 마감', tone: task.overdue ? 'danger' : 'warning' })), ...(businessId === 'business-1' ? [...additionalCourseTasks, ...assigneeTodayTasks(today)] : [])];
  if (roleId === 'leader' && businessId === 'business-1') { courseTasks.push(sharedSubmission); if (!session) courseTasks.push(...leaderPreviewTasks); }
  const displayedTasks = courseTasks.map(task => presentTask(taskChanges[businessId + ':' + task.id] ?? task, today));
  function changeTask(task: Task, action: TaskAction, memo: string | null, reviewActor: TaskEvent['actor'] = { id: 'leader-1', name: '예시 리더' }) {
    const key = businessId + ':' + task.id;
    const current = changesRef.current[key] ?? displayedTasks.find(item => item.id === task.id);
    if (!current) throw new Error('업무를 찾을 수 없습니다.');
    if (action === 'REVIEW' && roleId !== 'leader') throw new Error('승인 권한이 없습니다.');
    const actor = action === 'REVIEW' ? reviewActor : { id: session?.user.id ?? 'user-1', name: session?.user.name ?? '예시 사용자' };
    const next = transitionTask(current, action, memo, { id: crypto.randomUUID(), actor, createdAt: new Date().toISOString() });
    changesRef.current = { ...changesRef.current, [key]: next };
    setTaskChanges(changesRef.current);
  }
  function reviewTask(task: Task): 'already-reviewed' | void {
    const url = new URL(location.href);
    if (url.searchParams.get('reviewState') === 'conflict') {
      changeTask(task, 'REVIEW', null, { id: 'leader-2', name: '다른 예시 리더' });
      url.searchParams.delete('reviewState');
      history.replaceState(history.state, '', url);
      return 'already-reviewed';
    }
    changeTask(task, 'REVIEW', null);
  }
  function completeTask(task: Task, memo: string) { changeTask(task, 'COMPLETE', memo); }
  function cancelTask(task: Task, reason: string) { changeTask(task, 'CANCEL', reason); }
  const leaderTasksRef = useRef(displayedTasks);
  leaderTasksRef.current = displayedTasks;
  const reviewTaskRef = useRef(reviewTask);
  reviewTaskRef.current = reviewTask;
  const leaderSource = useMemo(() => session
    ? apiLeaderData(session.activeBusinessId ?? '', { orgUnitId: serverRole?.scopeType === 'ORG_UNIT' ? serverRole.scopeId ?? undefined : undefined, areaId: serverRole?.scopeType === 'AREA' ? serverRole.scopeId ?? undefined : undefined })
    : mockLeaderData(() => leaderTasksRef.current, task => reviewTaskRef.current(task), businessId),
    [session?.activeBusinessId, session?.activeRoleAssignmentId, Boolean(session), businessId]);
  const isLeaderPage = roleId === 'leader' && ['home', 'review', 'members', 'leader-approvals', 'documents'].includes(menu);
  const isLeaderHome = roleId === 'leader' && section === 'home' && menu === 'home';
  const isLeaderReview = roleId === 'leader' && menu === 'review';
  const assigneeDocuments = useMemo(() => ({
    documents: (query: string, page: number, signal: AbortSignal) => leaderDocumentApi.list(session?.activeBusinessId ?? '', query, page, signal),
    document: leaderDocumentApi.detail,
    documentFile: leaderDocumentApi.file,
  }), [session?.activeBusinessId]);
  const isAssigneeHome = roleId === 'assignee' && section === 'home' && menu === 'home';
  const isAssigneeTaskList = roleId === 'assignee' && ['tasks', 'completed'].includes(menu);
  const isAdminSection = roleId === 'admin' && section === 'home';
  const isPersonalSettings = section === 'settings' && menu === 'preferences';
  const isSettingsPage = isPersonalSettings || (isAdminSection && menu === 'environment');
  const resetChatPositionRef = useRef<(() => void) | null>(null);
  const resetChatPosition = () => resetChatPositionRef.current?.();
  const logoutFromSettings = session ? (busy ? undefined : onLogout) : () => message.info('로그인 세션이 없습니다.');
  const isAdminHome = isAdminSection && menu === 'home';
  const isCsvImport = isAdminSection && menu === 'csv-import';
  const isAdminCourseList = isAdminSection && menu === 'courses';
  const isAdminUsers = isAdminSection && (menu === 'users' || menu === 'approvals');
  const isAdminTemplateList = isAdminSection && menu === 'templates';
  useEffect(() => {
    const url = new URL(location.href);
    if (isAssigneeTaskList || isAdminSection || isPersonalSettings) {
      url.searchParams.set('view', isAdminHome ? 'admin' : menu);
      if (menu === 'task-review' && session?.activeBusinessId) {
        const previousBusiness = url.searchParams.get('business');
        if (previousBusiness && previousBusiness !== session.activeBusinessId) url.searchParams.delete('courseId');
        url.searchParams.set('business', session.activeBusinessId);
      } else url.searchParams.set('business', businessId);
    } else {
      for (const key of ['view', 'business', 'tab', 'q', 'course', 'area', 'sort', 'page']) url.searchParams.delete(key);
      if (!isLeaderReview) url.searchParams.delete('listState');
    }
    if (isLeaderPage) {
      url.searchParams.set('view', menu === 'home' ? 'leader' : menu);
      url.searchParams.set('business', businessId);
    }
    if (!isLeaderHome && !isAdminHome && !isAssigneeHome) url.searchParams.delete('homeState');
    if (!isLeaderReview && !isLeaderHome) url.searchParams.delete('reviewState');
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [isAdminHome, isAdminSection, isAssigneeTaskList, isLeaderHome, isLeaderReview, isLeaderPage, isPersonalSettings, businessId, menu, session?.activeBusinessId]);
  const menus = roleId === 'leader' ? homeMenus.leader : section === 'home' ? homeMenus[roleId] : otherMenus[section];
  const isRegistrationResult = isAdminCourseList && new URLSearchParams(location.search).get('mode') === 'result';
  const title = roleId === 'assignee' && isAssigneeTaskList ? menu === 'completed' ? '완료한 할 일' : '내 할 일' : isAdminSection && menu === 'environment' ? '환경 설정' : isAdminCourseList ? '과정·담당자 배정 목록' : menus.find(item => item.key === menu)?.label || sectionLabels[section];
  const createCourseUrl = coursePreviewUrl(location.href, businessId);
  createCourseUrl.searchParams.set('mode', 'create');
  createCourseUrl.searchParams.delete('homeState');
  const isCourseIndex = isAdminCourseList && !new URLSearchParams(location.search).has('courseId') && new URLSearchParams(location.search).get('mode') !== 'create';
  function changeMenu(next: string) {
    if (roleId === 'leader' && ['home', 'review', 'members', 'leader-approvals', 'documents'].includes(next)) setSection(next === 'documents' ? 'documents' : next === 'review' ? 'tasks' : ['members', 'leader-approvals'].includes(next) ? 'organization' : 'home');
    if (roleId === 'admin') setSection('home');
    if (roleId === 'assignee' && ['home', 'tasks', 'completed'].includes(next)) setSection(next === 'home' ? 'home' : 'tasks');
    if (next === menu) return;
    const url = new URL(location.href);
    for (const key of ['tab', 'q', 'course', 'area', 'sort', 'page', 'listState', 'homeState', 'reviewState', 'courseId', 'documentId', 'mode', 'orgUnitId', 'status', 'assignee', 'year', 'templateSave', 'userSave', 'importState']) url.searchParams.delete(key);
    history.replaceState(history.state, '', url);
    setMenu(next);
  }
  function changeSection(next: keyof typeof sectionLabels) { if (roleId === 'leader' && ['home', 'tasks', 'organization'].includes(next)) { setSection(next); setMenu(next === 'tasks' ? 'review' : next === 'organization' ? 'members' : 'home'); return; } setSection(next); setMenu((next === 'home' ? homeMenus[roleId] : otherMenus[next])[0].key); }
  const authenticatedLayout = session ? {
    chatUserId: session.user.id,
    onOpenChatScreen: (path: string) => {
      const target = resolveChatScreen(roleId, path);
      if (!target) return false;
      if (roleId === 'assignee' && target === 'documents') changeSection('documents');
      else changeMenu(target);
      return true;
    },
    userName: session.user.name,
    userEmail: session.user.email,
    businesses: (session.availableBusinesses ?? []).map(b => ({ value: b.id, label: b.name })),
    businessId: session.activeBusinessId ?? undefined,
    onBusinessChange: busy ? undefined : (id: string) => onContextChange?.(id, rolesForBusiness(session, id)[0]?.id ?? null),
    roles: rolesForBusiness(session, session.activeBusinessId ?? '').map(r => ({ value: r.id, label: roleAssignmentLabel(r) })),
    roleId: session.activeRoleAssignmentId ?? undefined,
    onRoleChange: busy ? undefined : (id: string) => onContextChange?.(session.activeBusinessId!, id),
    organizationName: session.application?.orgUnit?.name,
    scopeLines: [session.availableBusinesses?.find(b => b.id === session.activeBusinessId)?.name ?? '', serverRole ? roleAssignmentLabel(serverRole) : '역할 미배정'],
    onLogout: busy ? undefined : onLogout,
  } : {};
  return <WorkspaceLayout settingsPage={isSettingsPage} resetChatPositionRef={resetChatPositionRef} adminNavigation={roleId === "admin" ? { active: ({ approvals: "users", audit: "compliance", reports: "compliance", chatbot: "statistics", "csv-import": "courses", "task-review": "courses", guidelines: "statistics", "question-logs": "statistics", knowledge: "statistics" } as Record<string, string>)[menu] ?? menu, taskReview: menu === "task-review", navigate: changeMenu } : undefined} accountData={session ? undefined : accountMenuSeeds} notificationItems={roleId === "assignee" ? session ? undefined : assigneeHomeSeed.notifications : roleId === "leader" ? leaderSource.presentation?.notifications : undefined} onLogout={session ? onLogout : () => message.info('로그인 세션이 없습니다.')} assignee={roleId === "assignee"} leader={roleId === "leader"} className={isAdminTemplateList ? "min-[1440px]:[&_#workspace-content]:px-11" : (roleId === "assignee" || roleId === "leader") ? "workspace-assignee bg-(--ds-workspace)" : undefined} userName={roleId === "leader" ? "예시 리더" : "예시 사용자"} businesses={[{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }]} businessId={businessId} onBusinessChange={next => { setBusinessId(next === 'business-2' ? 'business-2' : 'business-1'); if (!isAdminCourseList) { setSection('home'); setMenu('home'); } }} roles={[{ value: 'assignee', label: '담당자' }, { value: 'leader', label: '리더' }, { value: 'admin', label: '관리자' }]} roleId={roleId} onRoleChange={next => { setRoleId(next === 'admin' ? 'admin' : next === 'leader' ? 'leader' : 'assignee'); setSection('home'); setMenu('home'); }} organizationName="조직 단위 1" activeSection={roleId === "assignee" && isAssigneeTaskList ? "tasks" : section} onSectionChange={changeSection} navigationTitle={roleId === 'admin' ? '시스템 관리' : roleId === 'leader' ? '조직 관리' : '나의 업무'} menuItems={roleId === "assignee" ? homeMenus.assignee : menus} activeMenu={isCsvImport ? 'courses' : menu} onMenuChange={changeMenu} scopeLines={[businessId === 'business-1' ? '사업 1 · 영역 1' : '사업 2 · 영역 1', roleId === 'assignee' ? '본인에게 배정된 업무' : '허용된 조직 · 영역']} title={isAdminTemplateList || isCsvImport || (isAdminUsers || isAdminCourseList) && session || isAdminSection && ['audit', 'compliance', 'statistics', 'question-logs', 'knowledge', 'guidelines', 'reports', 'chatbot'].includes(menu) || isRegistrationResult || (isAdminSection && menu === 'environment') ? undefined : isAssigneeHome || isLeaderHome ? `${session?.user.name ?? "예시 사용자"} 님, 오늘도 빛나는 하루!` : isAdminHome ? `${session?.user.name ?? "예시 사용자"} 님, 오늘도 빛나는 하루!` : title} description={isAdminTemplateList || isCsvImport || (isAdminUsers || isAdminCourseList) && session || isAdminSection && ['environment', 'audit', 'compliance', 'statistics', 'question-logs', 'knowledge', 'guidelines', 'reports', 'chatbot'].includes(menu) ? undefined : isRegistrationResult ? undefined : isAdminUsers ? (menu === 'approvals' ? '가입 신청자의 소속과 요청 역할을 확인합니다.' : '사용자의 역할과 조직·영역 접근 범위를 관리합니다.') : isAdminHome ? undefined : isAdminCourseList ? '과정 정보와 영역별 담당자 배정을 확인합니다.' : isAdminSection || roleId === "assignee" || isLeaderHome || isLeaderReview ? undefined : "목업으로 공통 레이아웃과 화면 전환을 확인하세요."} footer={<span>공통 레이아웃 · 개발용 미리보기</span>} onGuide={() => message.info('이용 가이드는 준비 중입니다.')} onSupport={() => message.info('문의 채널은 운영 설정 후 연결합니다.')} actions={isCsvImport || session && isAdminSection ? undefined : isCourseIndex ? <><Button onClick={() => changeMenu('csv-import')}>CSV 일괄 가져오기</Button><Button type="primary" href={createCourseUrl.href}>+ 과정 등록</Button></> : isAdminSection || roleId === "assignee" || roleId === "leader" ? undefined : <Button href={`${import.meta.env.BASE_URL}design-system`}>공통 UI 확인</Button>} {...authenticatedLayout}>
    {isPersonalSettings ? <WorkspaceSettings role={roleId === 'leader' ? 'LEADER' : 'ASSIGNEE'} session={session} assignment={serverRole} businessName={session ? session.availableBusinesses.find(item => item.id === session.activeBusinessId)?.name ?? '—' : businessId === 'business-1' ? '사업 1' : '사업 2'} onResetChat={resetChatPosition} onLogout={logoutFromSettings} /> : isAdminSection && menu === 'task-review' && session?.activeBusinessId ? <AdminTaskReviews key={session.activeBusinessId} businessId={session.activeBusinessId} source={leaderSource} initialCourseId={initialReviewCourseId} /> : isAdminSection && menu === 'guidelines' ? <AdminDocuments key={session?.activeBusinessId ?? businessId} source={leaderSource} businessId={session?.activeBusinessId ?? undefined} onNavigate={changeMenu} /> : isAdminSection && menu === 'reports' ? <ReportLayout active="reports" onNavigate={changeMenu} /> : isAdminSection && menu === 'chatbot' ? <AdminChatbotLayout active="chatbot" onNavigate={changeMenu} /> : isAdminSection && (menu === 'question-logs' || menu === 'knowledge') ? <AdminChatbotLayout active={menu} onNavigate={changeMenu}>{session?.activeBusinessId ? menu === 'knowledge' ? <AdminKnowledge key={session.activeBusinessId} businessId={session.activeBusinessId} onNavigate={changeMenu} /> : <AdminQuestionLogs key={session.activeBusinessId} businessId={session.activeBusinessId} onNavigate={changeMenu} /> : <FeedbackState state="empty" title="로그인 후 사용할 수 있습니다." description="질문 기록과 지식 관리는 서버 데이터만 사용하며 예시 화면을 제공하지 않습니다." />}</AdminChatbotLayout> : isAdminSection && menu === 'statistics' ? <AdminChatbotLayout active={menu} onNavigate={changeMenu}>{session?.activeBusinessId ? <QuestionStatistics key={session.activeBusinessId} businessId={session.activeBusinessId} /> : <QuestionStatisticsPreview key={businessId} businessId={businessId} />}</AdminChatbotLayout> : isAdminSection && menu === 'audit' ? <AuditLogsPreview businessName={session ? session.availableBusinesses?.find(b => b.id === session.activeBusinessId)?.name ?? '' : businessId === 'business-1' ? '사업 1' : '사업 2'} useAuditApi={Boolean(session?.activeBusinessId)} key={session?.activeBusinessId ?? businessId} auditBusinessId={session?.activeBusinessId ?? businessId} businessId={businessId} tasks={displayedTasks} onNavigate={changeMenu} /> : isAdminSection && menu === 'compliance' ? <ComplianceReportPreview key={businessId} businessId={businessId} onNavigate={changeMenu} /> : isAdminSection && menu === 'environment' ? <EnvironmentPreview session={session} onResetChat={resetChatPosition} onLogout={logoutFromSettings} key={session?.activeBusinessId ?? businessId} businessId={businessId} /> : isCsvImport ? (session?.activeBusinessId ? <AdminCourseCsv key={session.activeBusinessId} businessId={session.activeBusinessId} onBack={() => changeMenu('courses')} /> : <CsvImportPreview key={businessId} businessId={businessId} onBack={() => changeMenu('courses')} />) : isAdminHome ? <AdminHomePreview auditBusinessId={session?.activeBusinessId ?? undefined} key={session?.activeBusinessId ?? businessId} live={Boolean(session)} userName={session?.user.name ?? "예시 사용자"} onNavigate={changeMenu} /> : isAdminCourseList ? (session?.activeBusinessId ? <AdminCourses key={session.activeBusinessId + menu} businessId={session.activeBusinessId} onImport={() => changeMenu('csv-import')} /> : <CourseListPreview key={businessId} businessId={businessId} />) : isAdminUsers ? (session?.activeBusinessId ? <AdminUsers key={session.activeBusinessId + menu} businessId={session.activeBusinessId} businessName={session.availableBusinesses?.find(business => business.id === session.activeBusinessId)?.name ?? '—'} approvals={menu === 'approvals'} onNavigate={changeMenu} /> : <><div className="mb-4 flex justify-end"><Button onClick={() => changeMenu(menu === 'approvals' ? 'users' : 'approvals')}>{menu === 'approvals' ? '사용자 권한' : '가입 승인 대기'}</Button></div><AdminUsersPreview key={businessId + menu} businessId={businessId} approvals={menu === 'approvals'} /></>) : isAdminTemplateList ? (session?.activeBusinessId ? <TemplatePreview key={session.activeBusinessId} businessId={session.activeBusinessId} businesses={authenticatedLayout.businesses ?? []} onBusinessChange={authenticatedLayout.onBusinessChange} live /> : <TemplatePreview key={businessId} businessId={businessId} businesses={[{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }]} onBusinessChange={id => setBusinessId(id === 'business-2' ? 'business-2' : 'business-1')} />) : isLeaderPage ? <LeaderWorkspace key={`${session?.activeBusinessId ?? businessId}:${session?.activeRoleAssignmentId ?? roleId}:${menu}`} source={leaderSource} view={menu} userName={session?.user.name ?? "예시 리더"} scope={serverRole ? roleAssignmentLabel(serverRole) : "조직 단위 1 · 영역 1"} onNavigate={changeMenu} /> : session?.activeBusinessId && roleId === "assignee" && section === "documents" ? <LeaderDocuments key={session.activeBusinessId} source={assigneeDocuments} allowUpload={false} assignee /> : session && (isAssigneeHome || isAssigneeTaskList) ? (session.activeBusinessId ? <AssigneeWorkspace key={session.activeBusinessId + ":" + session.activeRoleAssignmentId} businessId={session.activeBusinessId} menu={menu} today={today} userId={session.user.id} userName={session.user.name} onNavigate={changeMenu} /> : <FeedbackState state="empty" title="선택된 사업이 없습니다." />) : isAssigneeHome ? <AssigneeHome content={assigneeHomeSeed} key={businessId} tasks={displayedTasks} today={today} userName={session?.user.name ?? "예시 사용자"} onNavigate={changeMenu} onComplete={completeTask} onCancelComplete={cancelTask} /> : isAssigneeTaskList ? <TaskListPreview completedOnly={menu === 'completed'} key={businessId + menu} onCancelComplete={cancelTask} onComplete={completeTask} tasks={displayedTasks} /> : <Card title="화면 본문"><FeedbackState state="empty" description={`${businessId === 'business-1' ? '사업 1' : '사업 2'} · ${title} 본문을 이 영역에 연결합니다.`} /><p className="ds-muted">{session ? '인증과 사업·역할 전환은 서버에 반영됩니다. 이 화면의 업무 데이터 API 연동은 후속 작업입니다.' : '사업·역할 선택과 메뉴 이동은 미리보기 상태에만 반영됩니다. 실제 인증·권한·캐시 연동은 후속 작업입니다.'}</p></Card>}
  </WorkspaceLayout>;
}
