import { Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { App, Card } from 'antd';
import type { AuthContext } from '../auth/types.ts';
import { activeRole, rolesForBusiness } from '../auth/authApi.ts';
import { roleAssignmentLabel } from '../auth/roleLabels.ts';
import { apiLeaderData } from '../leader/leaderData.ts';
import { useTaskToday } from '../tasks/useTaskToday.ts';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { WorkspaceLayout } from '../../shared/layout/WorkspaceLayout.tsx';
import { WorkspaceSettings } from './WorkspaceSettings.tsx';
import {
  adminMenuGroups,
  homeMenus,
  initialMenu,
  initialSection,
  leaderSection,
  leaderViews,
  otherMenus,
  resolveChatScreen,
  sectionLabels,
  type WorkspaceRole,
  type WorkspaceSection,
} from './navigation.ts';
import { documentApi } from '../documents/documentApi.ts';
import { lazyNamed, ScreenErrorBoundary, ScreenLoading } from '../../shared/lazy/lazyScreen.tsx';
import {
  loadAdminScreen,
  loadAssigneeWorkspace,
  loadLeaderDocuments,
  loadLeaderWorkspace,
} from './workspaceLoaders.ts';

// 역할별 화면은 따로 받는다. 담당자가 관리자 화면 코드까지 받지 않게 한다.
const AdminScreen = lazyNamed(loadAdminScreen, 'AdminScreen');
const LeaderWorkspace = lazyNamed(loadLeaderWorkspace, 'LeaderWorkspace');
const LeaderDocuments = lazyNamed(loadLeaderDocuments, 'LeaderDocuments');
const AssigneeWorkspace = lazyNamed(loadAssigneeWorkspace, 'AssigneeWorkspace');

export { resolveChatScreen } from './navigation.ts';

// 화면을 바꿀 때 이전 화면의 목록·상세 상태를 주소에서 지운다.
const menuStateParams = [
  'tab',
  'q',
  'course',
  'area',
  'sort',
  'page',
  'listState',
  'homeState',
  'reviewState',
  'courseId',
  'documentId',
  'mode',
  'orgUnitId',
  'status',
  'assignee',
  'year',
  'templateSave',
  'userSave',
  'importState',
];

export default function WorkspacePage({
  session,
  busy,
  onContextChange,
  onLogout,
}: {
  session: AuthContext;
  busy?: boolean;
  onContextChange?: (businessId: string, roleAssignmentId: string | null) => void;
  onLogout?: () => void;
}) {
  const { message } = App.useApp();
  const businessId = session.activeBusinessId ?? '';
  const businessName = session.availableBusinesses?.find((business) => business.id === session.activeBusinessId)?.name;
  const serverRole = activeRole(session);
  const roleId: WorkspaceRole =
    serverRole?.role === 'ADMIN' ? 'admin' : serverRole?.role === 'LEADER' ? 'leader' : 'assignee';
  const [initialView] = useState(() => new URLSearchParams(location.search).get('view'));
  const [initialReviewCourseId] = useState(() => {
    const params = new URLSearchParams(location.search);
    return !params.has('business') || params.get('business') === session.activeBusinessId
      ? (params.get('courseId') ?? '')
      : '';
  });
  const [section, setSection] = useState<WorkspaceSection>(() => initialSection(roleId, initialView));
  const [menu, setMenu] = useState(() => initialMenu(roleId, initialView));
  const today = useTaskToday();
  const leaderSource = useMemo(
    () =>
      apiLeaderData(businessId, {
        orgUnitId: serverRole?.scopeType === 'ORG_UNIT' ? (serverRole.scopeId ?? undefined) : undefined,
        areaId: serverRole?.scopeType === 'AREA' ? (serverRole.scopeId ?? undefined) : undefined,
      }),
    [businessId, session.activeRoleAssignmentId],
  );
  const assigneeDocuments = useMemo(
    () => ({
      documents: (query: string, page: number, signal: AbortSignal) =>
        documentApi.list(businessId, query, page, signal),
      document: documentApi.detail,
      documentFile: documentApi.file,
    }),
    [businessId],
  );
  const isLeaderPage = roleId === 'leader' && leaderViews.includes(menu);
  const isLeaderHome = roleId === 'leader' && section === 'home' && menu === 'home';
  const isLeaderReview = roleId === 'leader' && menu === 'review';
  const isAssigneeHome = roleId === 'assignee' && section === 'home' && menu === 'home';
  const isAssigneeTaskList = roleId === 'assignee' && ['tasks', 'completed'].includes(menu);
  const isAdminSection = roleId === 'admin' && section === 'home';
  const isAdminHome = isAdminSection && menu === 'home';
  const isPersonalSettings = section === 'settings' && menu === 'preferences';
  const isSettingsPage = isPersonalSettings || (isAdminSection && menu === 'environment');
  const resetChatPositionRef = useRef<(() => void) | null>(null);
  const resetChatPosition = () => resetChatPositionRef.current?.();
  const logout = busy ? undefined : onLogout;

  useEffect(() => {
    const url = new URL(location.href);
    if (isAssigneeTaskList || isAdminSection || isPersonalSettings) {
      url.searchParams.set('view', isAdminHome ? 'admin' : menu);
      if (menu === 'task-review' && session.activeBusinessId) {
        const previousBusiness = url.searchParams.get('business');
        if (previousBusiness && previousBusiness !== session.activeBusinessId) url.searchParams.delete('courseId');
      }
      url.searchParams.set('business', businessId);
    } else {
      for (const key of ['view', 'business', 'tab', 'q', 'course', 'area', 'sort', 'page'])
        url.searchParams.delete(key);
      if (!isLeaderReview) url.searchParams.delete('listState');
    }
    if (isLeaderPage) {
      url.searchParams.set('view', menu === 'home' ? 'leader' : menu);
      url.searchParams.set('business', businessId);
    }
    if (!isLeaderHome && !isAdminHome && !isAssigneeHome) url.searchParams.delete('homeState');
    if (!isLeaderReview && !isLeaderHome) url.searchParams.delete('reviewState');
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [
    isAdminHome,
    isAdminSection,
    isAssigneeTaskList,
    isAssigneeHome,
    isLeaderHome,
    isLeaderReview,
    isLeaderPage,
    isPersonalSettings,
    businessId,
    menu,
    session.activeBusinessId,
  ]);

  function changeMenu(next: string) {
    if (roleId === 'leader' && leaderViews.includes(next)) setSection(leaderSection(next));
    if (roleId === 'admin') setSection('home');
    if (roleId === 'assignee' && ['home', 'tasks', 'completed'].includes(next))
      setSection(next === 'home' ? 'home' : 'tasks');
    if (next === menu) return;
    const url = new URL(location.href);
    for (const key of menuStateParams) url.searchParams.delete(key);
    history.replaceState(history.state, '', url);
    setMenu(next);
  }
  function changeSection(next: WorkspaceSection) {
    if (roleId === 'leader' && ['home', 'tasks', 'organization'].includes(next)) {
      setSection(next);
      setMenu(next === 'tasks' ? 'review' : next === 'organization' ? 'members' : 'home');
      return;
    }
    setSection(next);
    setMenu((next === 'home' ? homeMenus[roleId] : otherMenus[next])[0].key);
  }
  function openChatScreen(path: string) {
    const target = resolveChatScreen(roleId, path);
    if (!target) return false;
    if (roleId === 'assignee' && target === 'documents') changeSection('documents');
    else changeMenu(target);
    return true;
  }

  const menus = roleId === 'leader' ? homeMenus.leader : section === 'home' ? homeMenus[roleId] : otherMenus[section];
  const greeting = `${session.user.name} 님, 오늘도 빛나는 하루!`;
  const title =
    roleId === 'admin'
      ? isAdminHome
        ? greeting
        : undefined
      : isAssigneeHome || isLeaderHome
        ? greeting
        : isAssigneeTaskList
          ? menu === 'completed'
            ? '완료한 할 일'
            : '내 할 일'
          : menus.find((item) => item.key === menu)?.label || sectionLabels[section];

  const content = isPersonalSettings ? (
    <WorkspaceSettings
      role={roleId === 'leader' ? 'LEADER' : 'ASSIGNEE'}
      session={session}
      assignment={serverRole}
      businessName={businessName ?? '—'}
      onResetChat={resetChatPosition}
      onLogout={logout}
    />
  ) : isAdminSection ? (
    <AdminScreen
      menu={menu}
      session={session}
      leaderSource={leaderSource}
      initialReviewCourseId={initialReviewCourseId}
      onNavigate={changeMenu}
      onBusinessChange={busy ? undefined : (id) => onContextChange?.(id, rolesForBusiness(session, id)[0]?.id ?? null)}
      onResetChat={resetChatPosition}
      onLogout={logout}
    />
  ) : isLeaderPage ? (
    <LeaderWorkspace
      key={`${businessId}:${session.activeRoleAssignmentId}:${menu}`}
      source={leaderSource}
      view={menu}
      userName={session.user.name}
      scope={serverRole ? roleAssignmentLabel(serverRole) : ''}
      onNavigate={changeMenu}
    />
  ) : !session.activeBusinessId ? (
    <FeedbackState state="empty" title="선택된 사업이 없습니다." />
  ) : roleId === 'assignee' && section === 'documents' ? (
    <LeaderDocuments key={businessId} source={assigneeDocuments} allowUpload={false} assignee />
  ) : isAssigneeHome || isAssigneeTaskList ? (
    <AssigneeWorkspace
      key={businessId + ':' + session.activeRoleAssignmentId}
      businessId={businessId}
      menu={menu}
      today={today}
      userId={session.user.id}
      userName={session.user.name}
      onNavigate={changeMenu}
    />
  ) : (
    <Card title="화면 본문">
      <FeedbackState state="empty" description={`${businessName ?? ''} · ${title} 본문을 이 영역에 연결합니다.`} />
      <p className="ds-muted">
        인증과 사업·역할 전환은 서버에 반영됩니다. 이 화면의 업무 데이터 API 연동은 후속 작업입니다.
      </p>
    </Card>
  );

  return (
    <WorkspaceLayout
      settingsPage={isSettingsPage}
      resetChatPositionRef={resetChatPositionRef}
      adminNavigation={
        roleId === 'admin'
          ? { active: adminMenuGroups[menu] ?? menu, taskReview: menu === 'task-review', navigate: changeMenu }
          : undefined
      }
      notificationItems={roleId === 'leader' ? leaderSource.presentation?.notifications : undefined}
      assignee={roleId === 'assignee'}
      leader={roleId === 'leader'}
      className={
        roleId === 'admin' && isAdminSection && menu === 'templates'
          ? 'min-[1440px]:[&_#workspace-content]:px-11'
          : roleId === 'admin'
            ? undefined
            : 'workspace-assignee bg-(--ds-workspace)'
      }
      activeSection={isAssigneeTaskList ? 'tasks' : section}
      onSectionChange={changeSection}
      navigationTitle={roleId === 'admin' ? '시스템 관리' : roleId === 'leader' ? '조직 관리' : '나의 업무'}
      menuItems={roleId === 'assignee' ? homeMenus.assignee : menus}
      activeMenu={isAdminSection && menu === 'csv-import' ? 'courses' : menu}
      onMenuChange={changeMenu}
      title={title}
      onGuide={() => message.info('이용 가이드는 준비 중입니다.')}
      onSupport={() => message.info('문의 채널은 운영 설정 후 연결합니다.')}
      chatUserId={session.user.id}
      onOpenChatScreen={openChatScreen}
      userName={session.user.name}
      userEmail={session.user.email}
      businesses={(session.availableBusinesses ?? []).map((business) => ({ value: business.id, label: business.name }))}
      businessId={session.activeBusinessId ?? undefined}
      onBusinessChange={busy ? undefined : (id) => onContextChange?.(id, rolesForBusiness(session, id)[0]?.id ?? null)}
      roles={rolesForBusiness(session, businessId).map((role) => ({
        value: role.id,
        label: roleAssignmentLabel(role),
      }))}
      roleId={session.activeRoleAssignmentId ?? undefined}
      onRoleChange={busy ? undefined : (id) => onContextChange?.(businessId, id)}
      organizationName={session.application?.orgUnit?.name}
      scopeLines={[businessName ?? '', serverRole ? roleAssignmentLabel(serverRole) : '역할 미배정']}
      onLogout={logout}
    >
      <ScreenErrorBoundary resetKey={`${section}:${menu}`}>
        <Suspense fallback={<ScreenLoading />}>{content}</Suspense>
      </ScreenErrorBoundary>
    </WorkspaceLayout>
  );
}
