import { formatTaskDate } from '../features/tasks/taskDates.ts';
import type { Task, TaskAction, TaskEvent } from '../features/tasks/types.ts';
import { useEffect, useRef, useState } from 'react';
import { App, Button, Card } from 'antd';
import { AssigneeCourseTasks } from '../features/assignee/AssigneeCourseTasks.tsx';
import { AssigneePriorityTasks } from '../features/assignee/AssigneePriorityTasks.tsx';
import { AssigneeSubmissions } from '../features/assignee/AssigneeSubmissions.tsx';
import { LeaderAreaProgress } from '../features/leader/LeaderAreaProgress.tsx';
import { LeaderActivityFeed } from '../features/leader/LeaderActivityFeed.tsx';
import { LeaderPendingSubmissions } from '../features/leader/LeaderPendingSubmissions.tsx';
import { LeaderCourseProgress } from '../features/leader/LeaderCourseProgress.tsx';
import { LeaderSummary } from '../features/leader/LeaderSummary.tsx';
import { AssigneeSummary } from '../features/assignee/AssigneeSummary.tsx';
import { FeedbackState } from '../shared/design-system/index.ts';
import { WorkspaceLayout } from '../shared/layout/WorkspaceLayout.tsx';

import { LeaderHomePreview } from './LeaderHomePreview.tsx';
import { TaskListPreview } from './TaskListPreview.tsx';
import { isCompleted, transitionTask } from './taskTransitions.ts';

type BusinessId = 'business-1' | 'business-2';
const summaries = {
  'business-1': { overdue: 1, dueToday: 1, dueSoon: 1, pendingReview: 1, reviewed: 1, dateLabel: formatTaskDate('2026-10-30') },
  'business-2': { overdue: 0, dueToday: 2, dueSoon: 3, pendingReview: 0, reviewed: 2, dateLabel: formatTaskDate('2026-10-30') },
};

const priorityTasks: Record<BusinessId, Task[]> = {
  'business-1': [
    { id: 'report', title: '중간 운영보고서 제출', course: '데이터 분석 실무 2기', area: '과정운영', dueDate: '2026-10-29', status: '마감 지남 · 1일 경과', overdue: true },
    { id: 'attendance', title: '출결 증빙자료 검수', course: '생성형 AI 실무 1기', area: '과정운영', dueDate: '2026-10-30', status: '오늘 마감 · 영업일 당김', shiftReason: `원래 기한 ${formatTaskDate('2026-10-31')} → 직전 영업일 ${formatTaskDate('2026-10-30')}로 1일 당김`, baseDate: '2026-10-01', offset: 30, rawDate: '2026-10-31', assigneeName: '예시 사용자 · 조직 단위 1' },
  ],
  'business-2': [
    { id: 'roster', title: '참여자 명단 확인', course: '과정 1', area: '과정운영', dueDate: '2026-10-30', status: '오늘 마감' },
    { id: 'materials', title: '교육 자료 검수', course: '과정 2', area: '과정운영', dueDate: '2026-10-30', status: '오늘 마감' },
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
  { id: 'final-report', title: '최종 결과보고서 제출', course: '클라우드 엔지니어 3기', area: '과정운영',
    baseDate: '2026-11-05', offset: 1, rawDate: '2026-11-06', dueDate: '2026-11-06', status: '진행 중',
    scheduleChange: { previousDueDate: '2026-11-05', latestDeadline: { baseDate: '2026-11-05', rawDate: '2026-11-06', dueDate: '2026-11-06' } },
  },
  { id: 'settlement', title: '강사 정산 내역 검토', course: '클라우드 엔지니어 3기', area: '과정운영',
    baseDate: '2026-11-04', offset: -2, rawDate: '2026-11-02', dueDate: '2026-11-02', status: '승인 대기', tone: 'warning', delegate: '예시 담당자',
    scheduleChange: { previousDueDate: '2026-11-02', latestDeadline: { baseDate: '2026-11-05', rawDate: '2026-11-03', dueDate: '2026-11-03' } },
    logs: [{ id: 'settlement-complete', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-30T00:20:00Z', memo: '정산 증빙을 대조하고 누락 항목을 확인했습니다.', rawDate: '2026-11-02', dueDate: '2026-11-02', reviewedAt: null }],
  },
  { id: 'graduates', title: '수료 대상자 명단 확정', course: '데이터 분석 실무 2기', area: '학습지원', dueDate: '2026-11-04', status: '마감 임박', tone: 'warning' },
  { id: 'survey', title: '수강생 만족도 조사 발송', course: '생성형 AI 실무 1기', area: '학습지원', dueDate: '2026-10-28', status: '완료 · 승인', tone: 'success', logs: [
    { id: 'survey-review', action: 'REVIEW', actor: { id: 'leader-1', name: '예시 리더' }, createdAt: '2026-10-28T07:00:00Z', memo: null, rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
    { id: 'survey-complete-2', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T06:00:00Z', memo: '누락 항목을 보완했습니다.\n최종 내용을 확인했습니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: '2026-10-28T07:00:00Z' },
    { id: 'survey-cancel', action: 'CANCEL', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T05:30:00Z', memo: '누락 항목 확인을 위해 완료를 취소합니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
    { id: 'survey-complete-1', action: 'COMPLETE', actor: { id: 'user-1', name: '예시 사용자' }, createdAt: '2026-10-28T05:00:00Z', memo: '1차 확인을 마쳤습니다.', rawDate: '2026-10-28', dueDate: '2026-10-28', reviewedAt: null },
  ] },
];

const homeMenus = {
  assignee: [{ key: 'home', label: '담당자 홈' }, { key: 'tasks', label: '내 할 일' }, { key: 'completed', label: '완료한 할 일' }],
  leader: [{ key: 'home', label: '리더 홈' }, { key: 'review', label: '완료 확인' }, { key: 'members', label: '팀 구성원' }],
  admin: [{ key: 'home', label: '관리자 홈' }, { key: 'users', label: '가입 승인·사용자 권한' }, { key: 'courses', label: '과정 관리' }, { key: 'templates', label: '할 일 템플릿' }],
};
const sectionLabels = { home: '홈', tasks: '업무', organization: '조직', documents: '문서', settings: '설정' };
const otherMenus = {
  tasks: [{ key: 'tasks', label: '과정별 할 일' }],
  organization: [{ key: 'members', label: '구성원' }],
  documents: [{ key: 'documents', label: '문서 목록' }],
  settings: [{ key: 'preferences', label: '환경 설정' }],
};

// 개발 전용 화면: 사용자·권한이나 세션을 생성하지 않는다.
export default function WorkspacePreview() {
  const { message } = App.useApp();
  const [businessId, setBusinessId] = useState<BusinessId>(() => new URLSearchParams(location.search).get('business') === 'business-2' ? 'business-2' : 'business-1');
  const [initialView] = useState(() => new URLSearchParams(location.search).get('view'));
  const [roleId, setRoleId] = useState<keyof typeof homeMenus>(() => ['leader', 'review'].includes(initialView ?? '') ? 'leader' : 'assignee');
  const [section, setSection] = useState<keyof typeof sectionLabels>('home');
  const [menu, setMenu] = useState(() => ['tasks', 'completed', 'review'].includes(initialView ?? '') ? initialView ?? 'home' : 'home');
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
  useEffect(() => {
    const url = new URL(location.href);
    if (isAssigneeTaskList) {
      url.searchParams.set('view', menu);
      url.searchParams.set('business', businessId);
    } else {
      for (const key of ['view', 'business', 'tab', 'q', 'course', 'area', 'sort', 'page']) url.searchParams.delete(key);
      if (!isLeaderReview) url.searchParams.delete('listState');
    }
    if (isLeaderHome || isLeaderReview) {
      url.searchParams.set('view', isLeaderReview ? 'review' : 'leader');
      url.searchParams.set('business', businessId);
    }
    if (!isLeaderHome) url.searchParams.delete('homeState');
    if (!isLeaderReview && !isLeaderHome) url.searchParams.delete('reviewState');
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [isAssigneeTaskList, isLeaderHome, isLeaderReview, businessId, menu]);
  const menus = section === 'home' ? homeMenus[roleId] : otherMenus[section];
  const title = menus.find(item => item.key === menu)?.label || sectionLabels[section];
  function changeMenu(next: string) {
    if (next === menu) return;
    const url = new URL(location.href);
    for (const key of ['tab', 'q', 'course', 'area', 'sort', 'page', 'listState', 'homeState', 'reviewState']) url.searchParams.delete(key);
    history.replaceState(history.state, '', url);
    setMenu(next);
  }
  function changeSection(next: keyof typeof sectionLabels) { setSection(next); setMenu((next === 'home' ? homeMenus[roleId] : otherMenus[next])[0].key); }
  return <WorkspaceLayout userName="예시 사용자" businesses={[{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }]} businessId={businessId} onBusinessChange={next => { setBusinessId(next); setSection('home'); setMenu('home'); }} roles={[{ value: 'assignee', label: '담당자' }, { value: 'leader', label: '리더' }, { value: 'admin', label: '관리자' }]} roleId={roleId} onRoleChange={next => { setRoleId(next); setSection('home'); setMenu('home'); }} organizationName="조직 단위 1" activeSection={section} onSectionChange={changeSection} navigationTitle={roleId === 'admin' ? '시스템 관리' : roleId === 'leader' ? '조직 관리' : '나의 업무'} menuItems={menus} activeMenu={menu} onMenuChange={changeMenu} scopeLines={[businessId === 'business-1' ? '사업 1 · 영역 1' : '사업 2 · 영역 1', roleId === 'assignee' ? '본인에게 배정된 업무' : '허용된 조직 · 영역']} title={title} description={isAssigneeHome || isLeaderHome || isLeaderReview ? undefined : "목업으로 공통 레이아웃과 화면 전환을 확인하세요."} breadcrumb={`${sectionLabels[section]} / ${title}`} footer={<span>공통 레이아웃 · 개발용 미리보기</span>} onGuide={() => message.info('이용 가이드는 준비 중입니다.')} onSupport={() => message.info('문의 채널은 운영 설정 후 연결합니다.')} actions={<Button href={`${import.meta.env.BASE_URL}design-system`}>공통 UI 확인</Button>}>
    {isLeaderHome ? <LeaderHomePreview key={businessId}><LeaderSummary counts={leaderCounts} activeCourses={leaderCourses.length} organizationName="조직 단위 1" /><div className="grid grid-cols-1 items-start min-[1051px]:grid-cols-[minmax(0,2fr)_minmax(0,1fr)] min-[1051px]:gap-5"><div><LeaderPendingSubmissions onViewAll={() => changeMenu("review")} key={businessId} tasks={displayedTasks} onReview={reviewTask} /><LeaderCourseProgress key={businessId} courses={leaderCourses} tasks={displayedTasks} /></div><div><LeaderAreaProgress organizationName="조직 단위 1" counts={leaderCounts} areas={leaderAreas} /><LeaderActivityFeed key={businessId} records={leaderActivity} /></div></div></LeaderHomePreview> : isLeaderReview ? <TaskListPreview component={LeaderPendingSubmissions} showFilters key={businessId} tasks={displayedTasks} onReview={reviewTask} /> : isAssigneeHome ? <><AssigneeSummary summary={summary} /><AssigneePriorityTasks key={businessId} tasks={remaining} onComplete={completeTask} /><div className="assignee-home-lower"><AssigneeCourseTasks key={businessId} onCancelComplete={cancelTask} onComplete={completeTask} tasks={displayedTasks} onViewAll={() => changeMenu("tasks")} /><AssigneeSubmissions onViewCompleted={() => changeMenu("completed")} key={businessId} tasks={displayedTasks} /></div></> : isAssigneeTaskList ? <TaskListPreview completedOnly={menu === 'completed'} key={businessId + menu} onCancelComplete={cancelTask} onComplete={completeTask} tasks={displayedTasks} /> : <Card title="화면 본문"><FeedbackState state="empty" description={`${businessId === 'business-1' ? '사업 1' : '사업 2'} · ${title} 본문을 이 영역에 연결합니다.`} /><p className="ds-muted">사업·역할 선택과 메뉴 이동은 미리보기 상태에만 반영됩니다. 실제 인증·권한·캐시 연동은 후속 작업입니다.</p></Card>}
  </WorkspaceLayout>;
}
