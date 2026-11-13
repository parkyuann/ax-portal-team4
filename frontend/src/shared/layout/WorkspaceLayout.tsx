import { Button, Select } from 'antd';
import { useDesignSystem } from '../design-system/index.ts';
import businessIcon from './assets/business.svg';
import bellIcon from './assets/bell.svg';
import homeIcon from './assets/home.svg';
import tasksIcon from './assets/tasks.svg';
import organizationIcon from './assets/organization.svg';
import documentsIcon from './assets/documents.svg';
import settingsIcon from './assets/settings.svg';
import './workspace-layout.css';

const sections = [
  { key: 'home', label: '홈', icon: homeIcon },
  { key: 'tasks', label: '업무', icon: tasksIcon },
  { key: 'organization', label: '조직', icon: organizationIcon },
  { key: 'documents', label: '문서', icon: documentsIcon },
  { key: 'settings', label: '설정', icon: settingsIcon },
] as const;

// 허용 사업·역할·메뉴는 호출 측에서 전달한다. 이 UI는 서버 권한 검사를 대체하지 않는다.
export function WorkspaceLayout({
  userName, businesses = [], businessId, onBusinessChange,
  roles = [], roleId, onRoleChange, organizationName,
  activeSection = 'home', onSectionChange, navigationTitle, menuItems = [],
  activeMenu, onMenuChange, scopeLines = [], title, description, actions,
  breadcrumb, children, footer, className, notificationCount = 0, onNotifications,
  onGuide, onSupport, onLogout,
}: {
  userName?: string; businesses?: { value: string; label: string }[]; businessId?: 'business-1' | 'business-2';
  onBusinessChange?: (value: 'business-1' | 'business-2') => void;
  roles?: { value: string; label: string }[]; roleId?: 'assignee' | 'leader' | 'admin';
  onRoleChange?: (value: 'assignee' | 'leader' | 'admin') => void; organizationName?: string;
  activeSection?: string; onSectionChange?: (value: typeof sections[number]['key']) => void;
  navigationTitle?: string; menuItems?: { key: string; label: string; disabled?: boolean }[];
  activeMenu?: string; onMenuChange?: (value: string) => void; scopeLines?: string[];
  title?: React.ReactNode; description?: React.ReactNode; actions?: React.ReactNode;
  className?: string; breadcrumb?: React.ReactNode; children?: React.ReactNode; footer?: React.ReactNode;
  notificationCount?: number; onNotifications?: () => void; onGuide?: () => void;
  onSupport?: () => void; onLogout?: () => void;
}) {
  const { mode, setMode } = useDesignSystem();
  return <div className={className ? "workspace " + className : "workspace"}>
    <a className="ds-skip-link" href="#workspace-content">본문으로 바로가기</a>
    <header className="workspace-header flex min-h-(--workspace-header-height) items-center gap-6 px-6 py-4 max-[1280px]:flex-wrap max-[1280px]:gap-y-3 max-[800px]:px-4">
      <div className="workspace-brand flex w-[244px] shrink-0 items-center gap-2.5 max-[800px]:mr-auto max-[800px]:w-auto"><span className="workspace-symbol grid size-8 place-items-center">AX</span><span>IT Lab AX System</span></div>
      <div className="workspace-business flex items-center gap-2"><img src={businessIcon} alt="" /><Select aria-label="사업 선택" value={businessId} options={businesses} onChange={onBusinessChange} disabled={!onBusinessChange || !businesses.length} placeholder="배정된 사업 없음" /></div>
      <span className="workspace-organization max-[1280px]:hidden">{organizationName || '소속 미배정'}</span>
      <div className="flex flex-1 items-center justify-end gap-3 max-[1280px]:flex-wrap max-[800px]:basis-full max-[800px]:justify-start">
        {onNotifications && <button className="workspace-notifications" onClick={onNotifications} aria-label={`알림함, ${notificationCount}건`}><img src={bellIcon} alt="" /><span>알림함</span>{notificationCount > 0 && <span className="workspace-count">{notificationCount}</span>}</button>}
        <Select className="workspace-theme" aria-label="색상 모드" value={mode} onChange={setMode} variant="borderless" options={[{ value: 'system', label: '시스템 테마' }, { value: 'light', label: '라이트' }, { value: 'dark', label: '다크' }]} />
        <Select className="workspace-role" aria-label="역할 선택" value={roleId} options={roles} onChange={onRoleChange} disabled={!onRoleChange || !roles.length} placeholder="역할 미배정" />
        <span className="workspace-user">{userName ? `${userName} 님` : '사용자'}</span>
        {onLogout && <Button type="text" onClick={onLogout}>로그아웃</Button>}
      </div>
    </header>
    <div className="flex min-h-[calc(100svh-var(--workspace-header-height))]">
      <nav className="workspace-rail flex flex-[0_0_var(--workspace-rail-width)] flex-col items-center gap-[26px] px-2 py-6" aria-label="전역 메뉴">{sections.map(section => <button key={section.key} className={activeSection === section.key ? 'is-active' : ''} aria-current={activeSection === section.key ? 'page' : undefined} onClick={() => onSectionChange?.(section.key)} disabled={!onSectionChange}><img src={section.icon} alt="" /><span>{section.label}</span></button>)}</nav>
      <aside className="workspace-sidebar flex-[0_0_var(--workspace-sidebar-width)] px-4 py-7 max-[800px]:basis-40 max-[800px]:px-3 max-[800px]:py-6">
        <nav aria-label="업무 메뉴"><h2>{navigationTitle}</h2><div className="workspace-menu flex flex-col gap-2">{menuItems.map(item => <button key={item.key} aria-current={activeMenu === item.key ? 'page' : undefined} className={activeMenu === item.key ? 'is-active' : ''} onClick={() => onMenuChange?.(item.key)} disabled={item.disabled || !onMenuChange}>{item.label}</button>)}</div></nav>
        <section className="workspace-scope mt-6 flex flex-col gap-2 p-3" aria-label="현재 접근 범위"><span>현재 접근 범위</span><strong>{organizationName || '소속 미배정'}</strong>{scopeLines.map((line, index) => <span key={index}>{line}</span>)}</section>
        {(onGuide || onSupport) && <div className="workspace-support mt-[72px] flex flex-col gap-3">{onGuide && <button onClick={onGuide}>이용 가이드 ↗</button>}{onSupport && <button onClick={onSupport}>시스템 문의</button>}</div>}
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <main id="workspace-content" className="workspace-content flex-1 p-8 max-[800px]:px-4 max-[800px]:py-6" tabIndex={-1}>
          {breadcrumb && <p className="workspace-breadcrumb">{breadcrumb}</p>}
          {(title || description || actions) && <div className="workspace-page-heading mb-6 flex items-center justify-between gap-6 max-[800px]:flex-wrap"><div><h1>{title}</h1>{description && <p>{description}</p>}</div>{actions && <div className="flex flex-wrap gap-3">{actions}</div>}</div>}
          {children}
        </main>
        <footer className="workspace-footer flex flex-wrap justify-between gap-3 px-8 pb-7 max-[800px]:px-4 max-[800px]:pb-6">{footer}<span>© IT Lab · 업무의 흐름을 하나로</span></footer>
      </div>
    </div>
  </div>;
}
