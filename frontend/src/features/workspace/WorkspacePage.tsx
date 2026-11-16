import { roleAssignmentLabel, roleName } from '../auth/roleLabels.ts';
import type { AuthContext } from '../auth/types.ts';
import { activeRole, rolesForBusiness } from '../auth/authApi.ts';
import { QuestionStatisticsPreview } from '../../dev/QuestionStatisticsPreview.tsx';
import { AuditLogsPreview } from '../../dev/AuditLogsPreview.tsx';
import '../../dev/audit-logs.css';
import { ComplianceReportPreview } from '../../dev/ComplianceReportPreview.tsx';
import { EnvironmentPreview } from '../../dev/EnvironmentPreview.tsx';
import { formatTaskDate } from '../tasks/taskDates.ts';
import type { Task, TaskAction, TaskEvent } from '../tasks/types.ts';
import { useEffect, useRef, useState } from 'react';
import { App, Button, Card } from 'antd';
import { AssigneeCourseTasks } from '../assignee/AssigneeCourseTasks.tsx';
import { AssigneePriorityTasks } from '../assignee/AssigneePriorityTasks.tsx';
import { AssigneeSubmissions } from '../assignee/AssigneeSubmissions.tsx';
import { LeaderAreaProgress } from '../leader/LeaderAreaProgress.tsx';
import { LeaderActivityFeed } from '../leader/LeaderActivityFeed.tsx';
import { LeaderPendingSubmissions } from '../leader/LeaderPendingSubmissions.tsx';
import { LeaderCourseProgress } from '../leader/LeaderCourseProgress.tsx';
import { LeaderSummary } from '../leader/LeaderSummary.tsx';
import { AssigneeSummary } from '../assignee/AssigneeSummary.tsx';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { WorkspaceLayout } from '../../shared/layout/WorkspaceLayout.tsx';

import { AdminUsersPreview } from '../../dev/AdminUsersPreview.tsx';
import { TemplatePreview } from '../../dev/TemplatePreview.tsx';
import { AdminHomePreview } from '../../dev/AdminHomePreview.tsx';
import { coursePreviewUrl } from '../../dev/coursePreview.ts';
import { LeaderHomePreview } from '../../dev/LeaderHomePreview.tsx';
import { CsvImportPreview, CsvTemplateButton } from '../../dev/CsvImportPreview.tsx';
import { CourseListPreview } from '../../dev/CourseListPreview.tsx';
import { TaskListPreview } from '../../dev/TaskListPreview.tsx';
import { isCompleted, transitionTask } from '../../dev/taskTransitions.ts';

type BusinessId = 'business-1' | 'business-2';
const summaries = {
  'business-1': { overdue: 1, dueToday: 1, dueSoon: 1, pendingReview: 1, reviewed: 1, dateLabel: formatTaskDate('2026-10-30') },
  'business-2': { overdue: 0, dueToday: 2, dueSoon: 3, pendingReview: 0, reviewed: 2, dateLabel: formatTaskDate('2026-10-30') },
};

const priorityTasks: Record<BusinessId, Task[]> = {
  'business-1': [
    { id: 'report', title: '업무 1', course: '과정 1', area: '영역 1', dueDate: '2026-10-29', status: '마감 지남 · 1일 경과', overdue: true },
    { id: 'attendance', title: '업무 2', course: '과정 2', area: '영역 1', dueDate: '2026-10-30', status: '오늘 마감 · 영업일 당김', shiftReason: `원래 기한 ${formatTaskDate('2026-10-31')} → 직전 영업일 ${formatTaskDate('2026-10-30')}로 1일 당김`, baseDate: '2026-10-01', offset: 30, rawDate: '2026-10-31', assigneeName: '예시 사용자 · 조직 단위 1' },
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
  leader: [{ key: 'home', label: '리더 홈' }, { key: 'review', label: '완료 확인' }, { key: 'members', label: '팀 구성원' }],
  admin: [{ key: 'home', label: '관리자 홈' }, { key: 'approvals', label: '가입 승인 대기' }, { key: 'users', label: '사용자 권한' }, { key: 'courses', label: '과정 관리' }, { key: 'templates', label: '할 일 템플릿' }, { key: 'environment', label: '환경 설정' }, { key: 'compliance', label: '이행 현황' }, { key: 'audit', label: '감사 로그' }, { key: 'statistics', label: 'AI 질문 통계' }],
};
const adminViews = ['admin', 'courses', 'templates', 'users', 'approvals', 'csv-import', 'environment', 'compliance', 'audit', 'statistics'];
const sectionLabels = { home: '홈', tasks: '업무', organization: '조직', documents: '문서', settings: '설정' };
const otherMenus = {
  tasks: [{ key: 'tasks', label: '과정별 할 일' }],
  organization: [{ key: 'members', label: '구성원' }],
  documents: [{ key: 'documents', label: '문서 목록' }],
  settings: [{ key: 'preferences', label: '환경 설정' }],
};

// 인증 경로는 서버 컨텍스트를 사용한다. 업무 데이터는 API 연동 전 예시 데이터다.
export default function WorkspacePage({ session, busy, onContextChange, onLogout }: {
  session?: AuthContext; busy?: boolean;
  onContextChange?: (businessId: string, roleAssignmentId: string | null) => void;
  onLogout?: () => void;
} = {}) {
  const { message } = App.useApp();
  const [businessId, setBusinessId] = useState<BusinessId>(() => new URLSearchParams(location.search).get('business') === 'business-2' ? 'business-2' : 'business-1');
  const [initialView] = useState(() => new URLSearchParams(location.search).get('view'));
  const [previewRoleId, setRoleId] = useState<keyof typeof homeMenus>(() => adminViews.includes(initialView ?? '') ? 'admin' : ['leader', 'review'].includes(initialView ?? '') ? 'leader' : 'assignee');
  const serverRole = session ? activeRole(session) : undefined;
  const roleId: keyof typeof homeMenus = session ? serverRole?.role === 'ADMIN' ? 'admin' : serverRole?.role === 'LEADER' ? 'leader' : 'assignee' : previewRoleId;
  const [section, setSection] = useState<keyof typeof sectionLabels>('home');
  const [menu, setMenu] = useState(() => ['tasks', 'completed', 'review', ...adminViews.slice(1)].includes(initialView ?? '') ? initialView ?? 'home' : 'home');
  const [taskChanges, setTaskChanges] = useState<Record<string, Task>>({});
  const changesRef = useRef(taskChanges);
  const tasks = priorityTasks[businessId];
  const courseTasks: Task[] = [...tasks.map<Task>(task => ({ ...task, status: task.overdue ? '마감 지남' : '오늘 마감', tone: task.overdue ? 'danger' : 'warning' })), ...(businessId === 'business-1' ? additionalCourseTasks : [])];
  if (roleId === 'leader' && businessId === 'business-1') courseTasks.push(sharedSubmission);
  const displayedTasks = courseTasks.map(task => taskChanges[businessId + ':' + task.id] ?? task);
  function changeTask(task: Task, action: TaskAction, memo: string | null, reviewActor: TaskEvent['actor'] = { id: 'leader-1', name: '예시 리더' }) {
    const key = businessId + ':' + task.id;
    const current = changesRef.current[key] ?? displayedTasks.find(item => item.id === task.id);
    if (!current) throw new Error('업무를 찾을 수 없습니다.');
    if (action === 'REVIEW' && roleId !== 'leader') throw new Error('승인 권한이 없습니다.');
    const actor = action === 'REVIEW' ? reviewActor : { id: 'user-1', name: '예시 사용자' };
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
  const remaining = displayedTasks.filter(task => tasks.some(priority => priority.id === task.id) && !isCompleted(task));
  const summary = {
    ...summaries[businessId],
    overdue: remaining.filter(task => task.overdue).length,
    dueToday: remaining.filter(task => !task.overdue).length,
    pendingReview: displayedTasks.filter(task => task.status === '승인 대기').length,
    reviewed: displayedTasks.filter(task => task.status === '완료 · 승인').length,
  };
  const openTasks = displayedTasks.filter(task => !isCompleted(task));
  const leaderCounts = {
    total: displayedTasks.length,
    done: displayedTasks.length - openTasks.length,
    overdue: openTasks.filter(task => task.overdue).length,
    awaitingReview: summary.pendingReview,
  };
  const leaderCourses = Object.entries(Object.groupBy(displayedTasks, task => task.course))
    .map(([courseName, rows]) => ({
      courseId: courseName,
      courseName,
      total: (rows ?? []).length,
      done: (rows ?? []).filter(isCompleted).length,
      overdue: (rows ?? []).filter(task => !isCompleted(task) && task.overdue).length,
    }));
  const leaderAreas = Object.entries(Object.groupBy(displayedTasks, task => task.area))
    .map(([name, rows]) => ({ name, total: (rows ?? []).length, done: (rows ?? []).filter(isCompleted).length }));
  const leaderActivity = displayedTasks.flatMap(task => (task.logs ?? []).map(log => ({
    ...log,
    taskTitle: task.title,
    courseName: task.course,
  })));
  const isLeaderHome = roleId === 'leader' && section === 'home' && menu === 'home';
  const isLeaderReview = roleId === 'leader' && section === 'home' && menu === 'review';
  const isAssigneeHome = roleId === 'assignee' && section === 'home' && menu === 'home';
  const isAssigneeTaskList = roleId === 'assignee' && ['tasks', 'completed'].includes(menu);
  const isAdminSection = roleId === 'admin' && section === 'home';
  const isAdminHome = isAdminSection && menu === 'home';
  const isCsvImport = isAdminSection && menu === 'csv-import';
  const isAdminCourseList = isAdminSection && menu === 'courses';
  const isAdminUsers = isAdminSection && (menu === 'users' || menu === 'approvals');
  const isAdminTemplateList = isAdminSection && menu === 'templates';
  useEffect(() => {
    const url = new URL(location.href);
    if (isAssigneeTaskList || isAdminSection) {
      url.searchParams.set('view', isAdminHome ? 'admin' : menu);
      url.searchParams.set('business', businessId);
    } else {
      for (const key of ['view', 'business', 'tab', 'q', 'course', 'area', 'sort', 'page']) url.searchParams.delete(key);
      if (!isLeaderReview) url.searchParams.delete('listState');
    }
    if (isLeaderHome || isLeaderReview) {
      url.searchParams.set('view', isLeaderReview ? 'review' : 'leader');
      url.searchParams.set('business', businessId);
    }
    if (!isLeaderHome && !isAdminHome) url.searchParams.delete('homeState');
    if (!isLeaderReview && !isLeaderHome) url.searchParams.delete('reviewState');
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [isAdminHome, isAdminSection, isAssigneeTaskList, isLeaderHome, isLeaderReview, businessId, menu]);
  const menus = section === 'home' ? homeMenus[roleId] : otherMenus[section];
  const isRegistrationResult = isAdminCourseList && new URLSearchParams(location.search).get('mode') === 'result';
  const title = isAdminSection && menu === 'environment' ? '환경 설정' : isCsvImport ? 'CSV 일괄 가져오기 · Dry Run' : isAdminCourseList ? '과정·담당자 배정 목록' : menus.find(item => item.key === menu)?.label || sectionLabels[section];
  const createCourseUrl = coursePreviewUrl(location.href, businessId);
  createCourseUrl.searchParams.set('mode', 'create');
  createCourseUrl.searchParams.delete('homeState');
  const isCourseIndex = isAdminCourseList && !new URLSearchParams(location.search).has('courseId') && new URLSearchParams(location.search).get('mode') !== 'create';
  function changeMenu(next: string) {
    if (next === menu) return;
    const url = new URL(location.href);
    for (const key of ['tab', 'q', 'course', 'area', 'sort', 'page', 'listState', 'homeState', 'reviewState', 'courseId', 'mode', 'orgUnitId', 'status', 'assignee', 'year', 'templateSave', 'userSave', 'importState']) url.searchParams.delete(key);
    history.replaceState(history.state, '', url);
    setMenu(next);
  }
  function changeSection(next: keyof typeof sectionLabels) { setSection(next); setMenu((next === 'home' ? homeMenus[roleId] : otherMenus[next])[0].key); }
  const authenticatedLayout = session ? {
    userName: session.user.name,
    businesses: (session.availableBusinesses ?? []).map(b => ({ value: b.id, label: b.name })),
    businessId: session.activeBusinessId ?? undefined,
    onBusinessChange: busy ? undefined : (id: string) => onContextChange?.(id, rolesForBusiness(session, id)[0]?.id ?? null),
    roles: rolesForBusiness(session, session.activeBusinessId ?? '').map(r => ({ value: r.id, label: roleAssignmentLabel(r) })),
    roleId: session.activeRoleAssignmentId ?? undefined,
    onRoleChange: busy ? undefined : (id: string) => onContextChange?.(session.activeBusinessId!, id),
    organizationName: undefined,
    scopeLines: [session.availableBusinesses?.find(b => b.id === session.activeBusinessId)?.name ?? '', serverRole ? roleAssignmentLabel(serverRole) : '역할 미배정'],
    onLogout: busy ? undefined : onLogout,
    footer: <span>업무 데이터는 예시입니다. 데이터 API 연동 예정</span>,
  } : {};
  return <WorkspaceLayout className={isAdminHome ? "workspace-admin-home" : undefined} userName="예시 사용자" businesses={[{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }]} businessId={businessId} onBusinessChange={next => { setBusinessId(next === 'business-2' ? 'business-2' : 'business-1'); if (!isAdminCourseList) { setSection('home'); setMenu('home'); } }} roles={[{ value: 'assignee', label: '담당자' }, { value: 'leader', label: '리더' }, { value: 'admin', label: '관리자' }]} roleId={roleId} onRoleChange={next => { setRoleId(next === 'admin' ? 'admin' : next === 'leader' ? 'leader' : 'assignee'); setSection('home'); setMenu('home'); }} organizationName="조직 단위 1" activeSection={section} onSectionChange={changeSection} navigationTitle={roleId === 'admin' ? '시스템 관리' : roleId === 'leader' ? '조직 관리' : '나의 업무'} menuItems={isAdminHome ? [...menus, { key: 'guidelines', label: '가이드라인 문서', disabled: true }] : menus} activeMenu={isCsvImport ? 'courses' : menu} onMenuChange={changeMenu} scopeLines={[businessId === 'business-1' ? '사업 1 · 영역 1' : '사업 2 · 영역 1', roleId === 'assignee' ? '본인에게 배정된 업무' : '허용된 조직 · 영역']} title={isRegistrationResult ? undefined : isAdminHome ? `${session?.user.name ?? "예시 사용자"} 님, 운영 현황을 확인하세요.` : title} description={isAdminSection && menu === 'environment' ? '공휴일·휴무일과 API 서비스 토큰을 관리합니다.' : isRegistrationResult ? undefined : isCsvImport ? '실제 데이터를 변경하지 않고 추가·변경 내용을 먼저 검증합니다.' : isAdminUsers ? (menu === 'approvals' ? '가입 신청자의 소속과 요청 역할을 확인합니다.' : '사용자의 역할과 조직·영역 접근 범위를 관리합니다.') : isAdminTemplateList ? '기준일·오프셋·리더 확인과 월 반복 규칙을 관리합니다.' : isAdminHome ? '현재 사업 · 조직 범위의 운영 관리 홈입니다.' : isAdminCourseList ? '과정 정보와 영역별 담당자 배정을 확인합니다.' : isAssigneeHome || isLeaderHome || isLeaderReview ? undefined : "목업으로 공통 레이아웃과 화면 전환을 확인하세요."} breadcrumb={isAdminHome ? <span className="admin-home-breadcrumb"><span>홈 / 관리자 홈</span><span>예시 데이터</span></span> : isAdminSection ? `홈 / 관리자 / ${(isCsvImport ? '과정 관리' : menus.find(item => item.key === menu)?.label)}` : `${sectionLabels[section]} / ${title}`} footer={<span>공통 레이아웃 · 개발용 미리보기</span>} onGuide={() => message.info('이용 가이드는 준비 중입니다.')} onSupport={() => message.info('문의 채널은 운영 설정 후 연결합니다.')} actions={isCsvImport ? <CsvTemplateButton businessId={businessId} /> : isAdminHome ? <Button className="admin-home-create" type="primary" href={createCourseUrl.href}>+ 과정 등록</Button> : isCourseIndex ? <><Button onClick={() => changeMenu('csv-import')}>CSV 일괄 가져오기</Button><Button type="primary" href={createCourseUrl.href}>+ 과정 등록</Button></> : isAdminSection ? undefined : <Button href={`${import.meta.env.BASE_URL}design-system`}>공통 UI 확인</Button>} {...authenticatedLayout}>
    {isAdminSection && menu === 'statistics' ? <QuestionStatisticsPreview key={businessId} businessId={businessId} onNavigate={changeMenu} /> : isAdminSection && menu === 'audit' ? <AuditLogsPreview key={businessId} businessId={businessId} tasks={displayedTasks} onNavigate={changeMenu} /> : isAdminSection && menu === 'compliance' ? <ComplianceReportPreview key={businessId} businessId={businessId} onNavigate={changeMenu} /> : isAdminSection && menu === 'environment' ? <EnvironmentPreview key={businessId} businessId={businessId} /> : isCsvImport ? <CsvImportPreview key={businessId} businessId={businessId} onBack={() => changeMenu('courses')} /> : isAdminHome ? <AdminHomePreview key={businessId} businessId={businessId} onNavigate={changeMenu} /> : isAdminCourseList ? <CourseListPreview key={businessId} businessId={businessId} /> : isAdminUsers ? <AdminUsersPreview key={businessId + menu} businessId={businessId} approvals={menu === 'approvals'} /> : isAdminTemplateList ? <TemplatePreview key={businessId} businessId={businessId} /> : isLeaderHome ? <LeaderHomePreview key={businessId}><LeaderSummary counts={leaderCounts} activeCourses={leaderCourses.length} organizationName="조직 단위 1" /><div className="grid grid-cols-1 items-start min-[1051px]:grid-cols-[minmax(0,2fr)_minmax(0,1fr)] min-[1051px]:gap-5"><div><LeaderPendingSubmissions onViewAll={() => changeMenu("review")} key={`pending:${businessId}`} tasks={displayedTasks} onReview={reviewTask} /><LeaderCourseProgress key={`progress:${businessId}`} courses={leaderCourses} tasks={displayedTasks} /></div><div><LeaderAreaProgress organizationName="조직 단위 1" counts={leaderCounts} areas={leaderAreas} /><LeaderActivityFeed key={businessId} records={leaderActivity} /></div></div></LeaderHomePreview> : isLeaderReview ? <TaskListPreview component={LeaderPendingSubmissions} showFilters key={`pending:${businessId}`} tasks={displayedTasks} onReview={reviewTask} /> : isAssigneeHome ? <><AssigneeSummary summary={summary} /><AssigneePriorityTasks key={businessId} tasks={remaining} onComplete={completeTask} /><div className="assignee-home-lower"><AssigneeCourseTasks key={`courses:${businessId}`} onCancelComplete={cancelTask} onComplete={completeTask} tasks={displayedTasks} onViewAll={() => changeMenu("tasks")} /><AssigneeSubmissions onViewCompleted={() => changeMenu("completed")} key={`submissions:${businessId}`} tasks={displayedTasks} /></div></> : isAssigneeTaskList ? <TaskListPreview completedOnly={menu === 'completed'} key={businessId + menu} onCancelComplete={cancelTask} onComplete={completeTask} tasks={displayedTasks} /> : <Card title="화면 본문"><FeedbackState state="empty" description={`${businessId === 'business-1' ? '사업 1' : '사업 2'} · ${title} 본문을 이 영역에 연결합니다.`} /><p className="ds-muted">{session ? '인증과 사업·역할 전환은 서버에 반영됩니다. 이 화면의 업무 데이터 API 연동은 후속 작업입니다.' : '사업·역할 선택과 메뉴 이동은 미리보기 상태에만 반영됩니다. 실제 인증·권한·캐시 연동은 후속 작업입니다.'}</p></Card>}
  </WorkspaceLayout>;
}
