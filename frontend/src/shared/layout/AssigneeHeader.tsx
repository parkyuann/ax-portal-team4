import { useRef } from 'react';
import { Select } from 'antd';
import { useDesignSystem } from '../design-system/index.ts';
import businessIcon from './assets/business.svg';
import bellIcon from './assets/bell.svg';
import lionFace from './assets/lion-face.png';
import moonLight from './assets/moon-light.svg';
import moonDark from './assets/moon-dark.svg';
import downLight from './assets/chevron-down-light.svg';
import downDark from './assets/chevron-down-dark.svg';

interface Option { value: string; label: string }
export function AssigneeHeader({ userName, businesses, businessId, onBusinessChange, roles, roleId, onRoleChange, activeSection, menuItems, onMenuChange, onLogout, notificationItems = [] }: {
  notificationItems?: { id: string; title: string }[];
  userName?: string; businesses: Option[]; businessId?: string; onBusinessChange?: (id: string) => void;
  roles: Option[]; roleId?: string; onRoleChange?: (id: string) => void; activeSection: string;
  menuItems: { key: string; label: string; disabled?: boolean }[]; onMenuChange?: (menu: string) => void; onLogout?: () => void;
}) {
  const { resolvedMode, setMode } = useDesignSystem();
  const profile = useRef<HTMLDetailsElement>(null);
  const notifications = useRef<HTMLDetailsElement>(null);
  const down = resolvedMode === 'dark' ? downDark : downLight;
  const popup = 'absolute top-full right-0 z-40 mt-2 grid w-64 max-w-[calc(100vw-100px)] gap-3 rounded-lg border border-solid border-(--ds-border) bg-(--ds-overlay) p-4 text-sm text-(--ds-text) shadow-lg';
  return <header className="workspace-header flex min-h-[73px] items-center justify-between gap-6 border-0 border-b border-solid border-(--ds-border) bg-(--ds-overlay) px-9 max-[800px]:flex-wrap max-[800px]:gap-y-2 max-[800px]:px-4 max-[800px]:py-3">
    <div className="flex min-h-[73px] min-w-0 items-center gap-6 max-[800px]:min-h-0 max-[600px]:flex-wrap max-[600px]:gap-2">
      <span className="flex min-h-[73px] shrink-0 w-[97px] items-center border-0 border-b-[3px] border-solid border-(--ds-text) text-xl font-bold max-[800px]:min-h-10">{activeSection === 'home' ? 'My Portal' : activeSection === 'tasks' ? '업무' : activeSection === 'documents' ? '문서' : '설정'}</span>
      <Select className="workspace-business min-w-0 w-[224px] max-w-[calc(100vw-120px)] [&_.ant-select-selector]:bg-transparent!" aria-label="사업 선택" value={businessId} options={businesses} onChange={onBusinessChange} disabled={!onBusinessChange || !businesses.length} placeholder="배정된 사업 없음" prefix={<img src={businessIcon} alt="" />} suffixIcon={<img src={down} alt="" />} />
    </div>
    <div className="flex shrink-0 items-center gap-4">
      <button type="button" aria-label={resolvedMode === 'dark' ? '라이트 모드로 전환' : '다크 모드로 전환'} onClick={() => setMode(resolvedMode === 'dark' ? 'light' : 'dark')} className="flex size-[42px] items-center justify-center rounded-full border border-solid border-(--ds-border) bg-transparent p-0"><img src={resolvedMode === 'dark' ? moonDark : moonLight} alt="" /></button>
      <details ref={notifications} className="relative" onKeyDown={event => { if (event.key === 'Escape' && notifications.current) { notifications.current.open = false; notifications.current.querySelector('summary')?.focus(); } }}><summary className="flex cursor-pointer list-none items-center [&::-webkit-details-marker]:hidden" aria-label="알림함"><img src={bellIcon} alt="" />{notificationItems.length > 0 && <span className="rounded bg-(--ds-brandTint) px-2 py-[3px] text-[11px] font-bold text-(--ds-link)">{notificationItems.length}</span>}</summary><div className={popup}><strong>알림함</strong>{notificationItems.length ? <ul className="m-0 grid list-none gap-3 p-0">{notificationItems.map(item => <li key={item.id} className="border-0 border-t border-solid border-(--ds-border) pt-3">{item.title}</li>)}</ul> : <p className="m-0 text-(--ds-secondary)">새 알림이 없습니다.</p>}</div></details>
      <span className="h-6 w-px bg-(--ds-border)" />
      <details ref={profile} className="relative" onKeyDown={event => { if (event.key === 'Escape' && profile.current) { profile.current.open = false; profile.current.querySelector('summary')?.focus(); } }}>
        <summary className="flex cursor-pointer list-none items-center gap-2 text-base font-bold [&::-webkit-details-marker]:hidden"><span className="relative size-[22px] overflow-hidden rounded-full bg-(--ds-subtle)"><img src={lionFace} alt="" className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none" /></span><span className="max-w-40 truncate">{userName ?? '사용자'}</span><img src={down} alt="" /></summary>
        <div className={popup}><strong>내 계정</strong><Select aria-label="역할 선택" value={roleId} options={roles} onChange={onRoleChange} disabled={!onRoleChange || !roles.length} />{menuItems.map(item => <button type="button" key={item.key} disabled={item.disabled || !onMenuChange} onClick={() => { onMenuChange?.(item.key); if (profile.current) profile.current.open = false; }} className="rounded border-0 bg-transparent p-2 text-left text-(--ds-text) hover:bg-(--ds-subtle)">{item.label}</button>)}{onLogout && <button type="button" onClick={onLogout} className="border-0 bg-transparent p-2 text-left text-(--ds-text)">로그아웃</button>}</div>
      </details>
    </div>
  </header>;
}
