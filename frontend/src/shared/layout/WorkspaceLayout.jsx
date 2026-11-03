import { Button, Select } from 'antd';
import { useDesignSystem } from '../design-system/index.js';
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
];

// 허용 사업·역할·메뉴는 호출 측에서 전달한다. 이 UI는 서버 권한 검사를 대체하지 않는다.
export function WorkspaceLayout({
  userName, businesses = [], businessId, onBusinessChange,
  roles = [], roleId, onRoleChange, organizationName,
  activeSection = 'home', onSectionChange, navigationTitle, menuItems = [],
  activeMenu, onMenuChange, scopeLines = [], title, description, actions,
  breadcrumb, children, footer, notificationCount = 0, onNotifications,
  onGuide, onSupport, onLogout,
}) {
  const { mode, setMode } = useDesignSystem();
  return <div className="workspace">
    <a className="ds-skip-link" href="#workspace-content">본문으로 바로가기</a>
    <header className="workspace-header">
      <div className="workspace-brand"><span className="workspace-symbol">AX</span><span>IT Lab AX System</span></div>
      <div className="workspace-business"><img src={businessIcon} alt="" /><Select aria-label="사업 선택" value={businessId} options={businesses} onChange={onBusinessChange} disabled={!onBusinessChange || !businesses.length} placeholder="배정된 사업 없음" /></div>
      <span className="workspace-organization">{organizationName || '소속 미배정'}</span>
      <div className="workspace-tools">
        {onNotifications && <button className="workspace-notifications" onClick={onNotifications} aria-label={`알림함, ${notificationCount}건`}><img src={bellIcon} alt="" /><span>알림함</span>{notificationCount > 0 && <span className="workspace-count">{notificationCount}</span>}</button>}
        <Select className="workspace-theme" aria-label="색상 모드" value={mode} onChange={setMode} variant="borderless" options={[{ value: 'system', label: '시스템 테마' }, { value: 'light', label: '라이트' }, { value: 'dark', label: '다크' }]} />
        <Select className="workspace-role" aria-label="역할 선택" value={roleId} options={roles} onChange={onRoleChange} disabled={!onRoleChange || !roles.length} placeholder="역할 미배정" />
        <span className="workspace-user">{userName ? `${userName} 님` : '사용자'}</span>
        {onLogout && <Button type="text" onClick={onLogout}>로그아웃</Button>}
      </div>
    </header>
    <div className="workspace-body">
      <nav className="workspace-rail" aria-label="전역 메뉴">{sections.map(section => <button key={section.key} className={activeSection === section.key ? 'is-active' : ''} aria-current={activeSection === section.key ? 'page' : undefined} onClick={() => onSectionChange?.(section.key)} disabled={!onSectionChange}><img src={section.icon} alt="" /><span>{section.label}</span></button>)}</nav>
      <aside className="workspace-sidebar">
        <nav aria-label="업무 메뉴"><h2>{navigationTitle}</h2><div className="workspace-menu">{menuItems.map(item => <button key={item.key} aria-current={activeMenu === item.key ? 'page' : undefined} className={activeMenu === item.key ? 'is-active' : ''} onClick={() => onMenuChange?.(item.key)} disabled={item.disabled || !onMenuChange}>{item.label}</button>)}</div></nav>
        <section className="workspace-scope" aria-label="현재 접근 범위"><span>현재 접근 범위</span><strong>{organizationName || '소속 미배정'}</strong>{scopeLines.map((line, index) => <span key={index}>{line}</span>)}</section>
        {(onGuide || onSupport) && <div className="workspace-support">{onGuide && <button onClick={onGuide}>이용 가이드 ↗</button>}{onSupport && <button onClick={onSupport}>시스템 문의</button>}</div>}
      </aside>
      <div className="workspace-main-column">
        <main id="workspace-content" className="workspace-content" tabIndex={-1}>
          {breadcrumb && <p className="workspace-breadcrumb">{breadcrumb}</p>}
          <div className="workspace-page-heading"><div><h1>{title}</h1>{description && <p>{description}</p>}</div>{actions && <div className="workspace-actions">{actions}</div>}</div>
          {children}
        </main>
        <footer className="workspace-footer">{footer}<span>© IT Lab · 업무의 흐름을 하나로</span></footer>
      </div>
    </div>
  </div>;
}
