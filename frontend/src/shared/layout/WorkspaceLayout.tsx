import { AccountControls } from './AccountControls.tsx';
import type { AccountMenuData } from './accountTypes.ts';
import { AssigneeHeader } from './AssigneeHeader.tsx';
import { useMemo, useState, useRef } from 'react';
import type { Ref } from 'react';
import { AiChatPanel } from '../ai-chat/AiChatPanel.tsx';
import type { ChatTurn } from '../ai-chat/chatApi.ts';
import { Select } from 'antd';
import { useDesignSystem } from '../design-system/index.ts';
import businessIcon from './assets/business.svg';
import homeIcon from './assets/home.svg';
import tasksIcon from './assets/tasks.svg';
import organizationIcon from './assets/organization.svg';
import documentsIcon from './assets/documents.svg';
import settingsIcon from './assets/settings.svg';
import lionFace from './assets/lion-face.png';
import personIcon from './assets/account/user.svg';
import logoutIcon from './assets/logout.svg';
import { AiChatLauncher } from './AiChatLauncher.tsx';

const sections = [
  { key: 'home', label: '홈', icon: homeIcon },
  { key: 'organization', label: '사용자', icon: organizationIcon },
  { key: 'tasks', label: '업무', icon: tasksIcon },
  { key: 'documents', label: '문서', icon: documentsIcon },
  { key: 'settings', label: '설정', icon: settingsIcon },
] as const;

import adminTemplateIcon from './assets/admin-template-menu.svg';
import adminChatbotIcon from './assets/admin-chatbot-menu.svg';

const adminSections = [
  { key: 'home', label: '홈', icon: homeIcon },
  { key: 'users', label: '사용자', icon: organizationIcon },
  { key: 'courses', label: '과정', icon: tasksIcon },
  { key: 'templates', label: '템플릿', icon: adminTemplateIcon },
  { key: 'environment', label: '설정', icon: settingsIcon },
  { key: 'compliance', label: '리포트', icon: documentsIcon },
  { key: 'statistics', label: '챗봇 관리', icon: adminChatbotIcon },
] as const;

function RailItem({ src, label, desktopClass }: { src: string; label: string; desktopClass?: string }) {
  return (
    <>
      <img src={src} alt="" className={['max-sm:hidden!', desktopClass].filter(Boolean).join(' ')} />
      <span>{label}</span>
      <span
        aria-hidden="true"
        className="order-first hidden size-5 shrink-0 bg-current mask-position-center mask-no-repeat mask-contain max-sm:block"
        style={{ maskImage: `url("${src}")` }}
      />
    </>
  );
}

// 허용 사업·역할·메뉴는 호출 측에서 전달한다. 이 UI는 서버 권한 검사를 대체하지 않는다.
export function WorkspaceLayout({
  userName,
  userEmail,
  businesses = [],
  businessId,
  onBusinessChange,
  roles = [],
  roleId,
  onRoleChange,
  organizationName,
  activeSection = 'home',
  onSectionChange,
  navigationTitle,
  menuItems = [],
  activeMenu,
  onMenuChange,
  scopeLines = [],
  title,
  description,
  actions,
  breadcrumb,
  children,
  footer,
  className,
  accountData,
  onGuide,
  onSupport,
  onLogout,
  assignee = false,
  leader = false,
  notificationItems,
  adminNavigation,
  chatUserId,
  onOpenChatScreen,
  settingsPage,
  resetChatPositionRef,
}: {
  settingsPage?: boolean;
  resetChatPositionRef?: Ref<() => void>;
  chatUserId?: string;
  onOpenChatScreen?: (path: string) => boolean;
  adminNavigation?: { active: string; taskReview?: boolean; navigate: (menu: string) => void };
  accountData?: AccountMenuData;
  assignee?: boolean;
  leader?: boolean;
  notificationItems?: { id: string; title: string }[];
  userName?: string;
  userEmail?: string;
  businesses?: { value: string; label: string }[];
  businessId?: string;
  onBusinessChange?: (value: string) => void;
  roles?: { value: string; label: string }[];
  roleId?: string;
  onRoleChange?: (value: string) => void;
  organizationName?: string;
  activeSection?: string;
  onSectionChange?: (value: (typeof sections)[number]['key']) => void;
  navigationTitle?: string;
  menuItems?: { key: string; label: string; disabled?: boolean }[];
  activeMenu?: string;
  onMenuChange?: (value: string) => void;
  scopeLines?: string[];
  title?: React.ReactNode;
  description?: React.ReactNode;
  actions?: React.ReactNode;
  className?: string;
  breadcrumb?: React.ReactNode;
  children?: React.ReactNode;
  footer?: React.ReactNode;
  notificationCount?: number;
  onNotifications?: () => void;
  onGuide?: () => void;
  onSupport?: () => void;
  onLogout?: () => void;
}) {
  const portal = assignee || leader || Boolean(adminNavigation);
  const useDocumentLayout = assignee && activeSection === 'documents';
  const openAccountInfo = useRef<(trigger: HTMLButtonElement) => void>(null);
  const sidebar = useRef<HTMLDetailsElement>(null);
  const [railOpen, setRailOpen] = useState(true);
  const [chatOpen, setChatOpen] = useState(false);
  const chatHistory = useMemo(() => ({ current: [] as ChatTurn[] }), [chatUserId, businessId, roleId]);
  const { mode, setMode } = useDesignSystem();
  const content = (
    <div
      className={`workspace flex min-h-svh max-sm:pb-[calc(64px+env(safe-area-inset-bottom))] max-sm:[--chat-min-bottom:calc(76px+env(safe-area-inset-bottom))] ${leader ? '[--ds-font-body:LeaderPretendard] [--ds-font-heading:LeaderSuite] font-(family-name:--ds-font-body)' : ''} ${portal ? 'bg-(--ds-workspace)' : 'bg-(--ds-page)'} [--workspace-header-height:75px] [--workspace-rail-width:97px] [--workspace-sidebar-width:184px] [&_button]:cursor-pointer [&_button:disabled]:cursor-default [&_button:disabled]:opacity-50 ${className ?? ''}`}
    >
      <a className="ds-skip-link" href="#workspace-content">
        본문으로 바로가기
      </a>
      <nav
        id="workspace-rail"
        aria-label="전역 메뉴"
        className={`workspace-rail ${railOpen ? '' : 'max-[1100px]:hidden!'} bg-(--ds-navRail) [&_button]:w-15 [&_button]:min-h-15 [&_button]:flex [&_button]:flex-col [&_button]:items-center [&_button]:justify-center [&_button]:gap-1 [&_button]:rounded-lg [&_button]:border-0 [&_button]:bg-transparent [&_button]:text-(--ds-navRailText) [&_button]:text-xs! [&_button]:leading-[18px]! [&_button]:p-0! [&_button:hover]:bg-(--ds-navRailActive) [&_button.is-active]:bg-(--ds-navRailActive) [&_button:focus-visible]:outline-(--ds-navRailText) sticky top-0 flex h-svh w-[97px] shrink-0 flex-col items-center gap-6 overflow-y-auto px-2 py-4 max-sm:fixed max-sm:inset-x-0 max-sm:top-auto max-sm:bottom-0 max-sm:z-20 max-sm:h-auto max-sm:min-h-16 max-sm:w-full max-sm:flex-row max-sm:justify-center max-sm:gap-0 max-sm:border-t max-sm:border-(--ds-border) max-sm:bg-(--ds-workspaceSurface) max-sm:px-1 max-sm:pt-0 max-sm:pb-[env(safe-area-inset-bottom)] max-sm:[&_button]:min-h-16 max-sm:[&_button]:w-full max-sm:[&_button]:gap-0.5 max-sm:[&_button]:rounded-none max-sm:[&_button]:text-[10px]! max-sm:[&_button]:leading-tight! max-sm:[&_button]:text-(--ds-secondary) max-sm:[&_button:hover]:bg-transparent max-sm:[&_button.is-active]:bg-transparent max-sm:[&_button.is-active]:text-(--ds-brand) max-sm:[&_button.is-active]:font-bold`}
      >
        <div className={`${portal ? '' : 'mb-2'} flex flex-col items-center gap-1 max-sm:hidden`}>
          <span className="relative h-14 w-[57px] shrink-0 overflow-hidden rounded-lg bg-(--ds-primaryText)">
            <img
              src={lionFace}
              alt=""
              className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none"
            />
          </span>
          <span className="text-xs text-(--ds-navRailText)">LION TIME</span>
        </div>
        <div className="flex flex-col gap-3 max-sm:w-full max-sm:flex-row max-sm:gap-0 max-sm:[&>button]:min-w-0 max-sm:[&>button]:flex-1">
          {(adminNavigation ? adminSections : sections.filter((item) => !assignee || item.key !== 'organization')).map(
            (item) => {
              const active = item.key === (adminNavigation?.active ?? activeSection);
              return (
                <button
                  key={item.key}
                  type="button"
                  className={active ? 'is-active' : undefined}
                  aria-current={active ? 'page' : undefined}
                  disabled={!adminNavigation && !onSectionChange}
                  onClick={() => {
                    if (adminNavigation) {
                      const compact = matchMedia('(width < 1280px)').matches;
                      adminNavigation.navigate(
                        compact && item.key === 'compliance'
                          ? 'reports'
                          : compact && item.key === 'statistics'
                            ? 'chatbot'
                            : item.key,
                      );
                    } else if (sections.some((section) => section.key === item.key))
                      onSectionChange?.(item.key as (typeof sections)[number]['key']);
                  }}
                >
                  <RailItem
                    src={item.icon}
                    label={item.label}
                    desktopClass={
                      adminNavigation && item.key !== 'templates' && item.key !== 'statistics'
                        ? 'size-5 brightness-0 invert'
                        : undefined
                    }
                  />
                </button>
              );
            },
          )}
          {assignee && (
            <button
              type="button"
              className="hidden! max-sm:flex!"
              onClick={(event) => openAccountInfo.current?.(event.currentTarget)}
            >
              <RailItem src={personIcon} label="내정보" />
            </button>
          )}
        </div>
        {portal && onLogout && (
          <button type="button" className="mt-auto max-sm:hidden!" onClick={onLogout}>
            <img src={logoutIcon} alt="" />
            <span>로그아웃</span>
          </button>
        )}
      </nav>
      <div className="flex min-w-0 flex-1 flex-col">
        {portal ? (
          <AssigneeHeader
            notificationUserId={chatUserId}
            openAccountInfo={assignee ? openAccountInfo : undefined}
            railOpen={railOpen}
            onToggleRail={() => setRailOpen((value) => !value)}
            sectionTitle={
              settingsPage
                ? '설정'
                : adminNavigation &&
                  (adminNavigation.taskReview
                    ? '업무'
                    : adminNavigation.active === 'home'
                      ? 'My Portal'
                      : adminNavigation.active === 'users'
                        ? '권한 관리'
                        : adminNavigation.active === 'templates'
                          ? '템플릿'
                          : adminSections.find((item) => item.key === adminNavigation.active)?.label)
            }
            accountData={accountData}
            organizationName={organizationName}
            leader={leader}
            notificationItems={notificationItems}
            userName={userName}
            userEmail={userEmail}
            businesses={businesses}
            businessId={businessId}
            onBusinessChange={onBusinessChange}
            roles={roles}
            roleId={roleId}
            onRoleChange={onRoleChange}
            activeSection={activeSection}
            onLogout={onLogout}
          />
        ) : (
          <header className="workspace-header ds-workspace-surface border-b border-(--ds-border) flex min-h-(--workspace-header-height) items-center gap-6 px-9 py-3 max-[1280px]:flex-wrap max-[1280px]:gap-y-3 max-[800px]:px-4">
            <div className="workspace-brand font-bold text-lg text-(--ds-text) flex w-auto shrink-0 items-center gap-2.5 max-[800px]:mr-auto max-[800px]:w-auto">
              <button
                type="button"
                aria-controls="workspace-rail"
                aria-expanded={railOpen}
                onClick={() => setRailOpen((value) => !value)}
                className="hidden min-h-11 rounded-md px-2 text-sm max-[1100px]:inline-flex max-[1100px]:items-center"
              >
                메뉴
              </button>
              <span>LION TIME System</span>
            </div>
            <div className="workspace-business min-w-0 [&>img]:shrink-0 [&_.ant-select]:w-[214px] [&_.ant-select]:max-w-[calc(100vw-120px)] flex items-center gap-2">
              <img src={businessIcon} alt="" />
              <Select
                aria-label="사업 선택"
                value={businessId}
                options={businesses}
                onChange={onBusinessChange}
                disabled={!onBusinessChange || !businesses.length}
                placeholder="배정된 사업 없음"
              />
            </div>
            <span className="workspace-organization text-(--ds-secondary) text-sm max-w-48 truncate max-[1280px]:hidden">
              {organizationName || '현재 역할 범위'}
            </span>
            <div className="flex flex-1 items-center justify-end gap-3 max-[1280px]:flex-wrap max-[800px]:basis-full max-[800px]:justify-start">
              <Select
                className="workspace-theme w-28"
                aria-label="색상 모드"
                value={mode}
                onChange={setMode}
                variant="borderless"
                options={[
                  { value: 'system', label: '시스템 테마' },
                  { value: 'light', label: '라이트' },
                  { value: 'dark', label: '다크' },
                ]}
              />
              <AccountControls
                notificationUserId={chatUserId}
                key={JSON.stringify([chatUserId, businessId, roleId])}
                userName={userName}
                userEmail={userEmail}
                organizationName={organizationName}
                businessName={businesses.find((item) => item.value === businessId)?.label}
                roles={roles}
                roleId={roleId}
                onRoleChange={onRoleChange}
                onLogout={onLogout}
                notificationItems={notificationItems}
                data={accountData}
              />
            </div>
          </header>
        )}
        <div
          className={
            settingsPage || leader || useDocumentLayout || adminNavigation?.taskReview
              ? 'relative flex min-w-0 flex-col'
              : portal
                ? 'relative flex min-w-0 flex-col px-9 max-[1100px]:px-8 max-sm:px-5'
                : 'flex min-w-0 flex-col px-9 pt-4 max-[800px]:px-4'
          }
        >
          {!portal && (
            <details
              ref={sidebar}
              onKeyDown={(event) => {
                if (event.key === 'Escape' && sidebar.current) {
                  sidebar.current.open = false;
                  sidebar.current.querySelector('summary')?.focus();
                }
              }}
              className="workspace-sidebar bg-(--ds-workspaceSurface) border-r border-(--ds-border) min-w-0 [&_h2]:mb-6 [&_h2]:text-xs [&_h2]:text-(--ds-secondary) w-full rounded-lg border border-solid border-(--ds-border) px-4 py-3"
            >
              <summary className="cursor-pointer text-sm">
                {navigationTitle} · {menuItems.find((item) => item.key === activeMenu)?.label || '현재 접근 범위'}
              </summary>
              <nav aria-label="업무 메뉴">
                <h2>{navigationTitle}</h2>
                <div className="workspace-menu [&_button]:text-left [&_button]:max-w-full [&_button]:min-h-10 [&_button]:px-3 [&_button]:py-2.5 [&_button]:border-0 [&_button]:rounded-md [&_button]:bg-transparent [&_button]:text-(--ds-text) [&_button]:text-sm [&_button]:wrap-anywhere [&_button:hover]:bg-(--ds-subtle) [&_button.is-active]:bg-(--ds-brandTintOnSurface) [&_button.is-active]:text-(--ds-link) [&_button.is-active]:font-bold mt-4 flex flex-wrap gap-2">
                  {menuItems.map((item) => (
                    <button
                      key={item.key}
                      aria-current={activeMenu === item.key ? 'page' : undefined}
                      className={activeMenu === item.key ? 'is-active' : ''}
                      onClick={() => onMenuChange?.(item.key)}
                      disabled={item.disabled || !onMenuChange}
                    >
                      {item.label}
                    </button>
                  ))}
                </div>
              </nav>
              <section
                className="workspace-scope rounded-lg bg-(--ds-subtle) text-(--ds-secondary) text-xs wrap-anywhere [&_strong]:text-(--ds-text) [&_strong]:text-sm mt-6 flex flex-col gap-2 p-3"
                aria-label="현재 접근 범위"
              >
                <span>현재 접근 범위</span>
                <strong>{organizationName || '소속 미배정'}</strong>
                {scopeLines.map((line, index) => (
                  <span key={index}>{line}</span>
                ))}
              </section>
              {(onGuide || onSupport) && (
                <div className="workspace-support [&_button]:border-0 [&_button]:bg-transparent [&_button]:text-left [&_button]:text-xs [&_button]:text-(--ds-secondary) mt-4 flex flex-col gap-3">
                  {onGuide && <button onClick={onGuide}>이용 가이드 ↗</button>}
                  {onSupport && <button onClick={onSupport}>시스템 문의</button>}
                </div>
              )}
            </details>
          )}
          <div className="flex min-w-0 flex-1 flex-col">
            <main
              id="workspace-content"
              className={`workspace-content min-w-0 outline-none flex-1 ${settingsPage || leader || useDocumentLayout || adminNavigation?.taskReview ? 'p-0' : `px-5 ${portal ? 'pt-12 pb-8' : 'py-8'} max-[1100px]:px-0 max-[1100px]:py-8 max-sm:py-5`}`}
              tabIndex={-1}
            >
              {!leader && breadcrumb && (
                <p className="workspace-breadcrumb mb-4 text-xs text-(--ds-secondary) wrap-anywhere">{breadcrumb}</p>
              )}
              {!settingsPage &&
                !leader &&
                !useDocumentLayout &&
                !adminNavigation?.taskReview &&
                (title || description || actions) && (
                  <div className="workspace-page-heading [&_h1]:text-[28px] [&_h1]:leading-10 [&_h1]:m-0 [&_p]:mt-1.5 [&_p]:text-sm [&_p]:text-(--ds-secondary) wrap-anywhere mb-7 flex items-center justify-between gap-6 max-[800px]:flex-wrap max-sm:mb-4 max-sm:gap-3 max-sm:[&_h1]:text-2xl max-sm:[&_h1]:leading-8 max-sm:[&_h1]:break-keep">
                    <div>
                      <h1>{title}</h1>
                      {description && <p>{description}</p>}
                    </div>
                    {actions && <div className="flex flex-wrap gap-3">{actions}</div>}
                  </div>
                )}
              <div className="workspace-body min-w-0 max-w-full [overflow-wrap:anywhere]">{children}</div>
            </main>
            {!portal && (
              <footer className="workspace-footer text-xs text-(--ds-secondary) wrap-anywhere flex flex-wrap justify-between gap-3 px-8 pb-28 max-[800px]:px-4 max-[800px]:pb-6">
                {footer}
                <span>© IT Lab · 업무의 흐름을 하나로</span>
              </footer>
            )}
          </div>
        </div>
      </div>
      <AiChatLauncher
        resetPositionRef={resetChatPositionRef}
        chatOpen={chatOpen}
        onOpen={() => setChatOpen(true)}
        onClose={() => setChatOpen(false)}
        renderChat={(floatingClose) => (
          <AiChatPanel
            key={JSON.stringify([chatUserId, businessId, roleId])}
            businessId={chatUserId ? businessId : undefined}
            history={chatHistory}
            onOpenScreen={(path) => {
              if (!onOpenChatScreen?.(path)) return false;
              setChatOpen(false);
              return true;
            }}
            onClose={() => setChatOpen(false)}
            floatingClose={floatingClose}
          />
        )}
      />
    </div>
  );
  return content;
}
