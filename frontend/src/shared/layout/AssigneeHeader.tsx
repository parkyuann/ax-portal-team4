import { AccountControls } from './AccountControls.tsx';
import type { AccountMenuData } from './accountTypes.ts';
import { Select } from 'antd';
import { useDesignSystem } from '../design-system/index.ts';
import businessIcon from './assets/business.svg';
import businessDark from './assets/business-dark.svg';
import moonLight from './assets/moon-light.svg';
import moonDark from './assets/moon-dark.svg';
import downLight from './assets/chevron-down-light.svg';
import downDark from './assets/chevron-down-dark.svg';

interface Option { value: string; label: string }
export function AssigneeHeader({ userName, businesses, businessId, onBusinessChange, roles, roleId, onRoleChange, activeSection, menuItems, onMenuChange, onLogout, leader = false, notificationItems = [], accountData, organizationName, sectionTitle }: {
  sectionTitle?: string;
  accountData?: AccountMenuData; organizationName?: string; leader?: boolean; notificationItems?: { id: string; title: string }[];
  userName?: string; businesses: Option[]; businessId?: string; onBusinessChange?: (id: string) => void;
  roles: Option[]; roleId?: string; onRoleChange?: (id: string) => void; activeSection: string;
  menuItems: { key: string; label: string; disabled?: boolean }[]; onMenuChange?: (menu: string) => void; onLogout?: () => void;
}) {
  const { resolvedMode, setMode } = useDesignSystem();
  const down = resolvedMode === 'dark' ? downDark : downLight;
  return <header className="workspace-header flex min-h-[73px] items-center justify-between gap-6 border-0 border-b border-solid border-(--ds-border) bg-(--ds-overlay) px-9 max-[800px]:flex-wrap max-[800px]:gap-y-2 max-[800px]:px-4 max-[800px]:py-3">
    <div className="flex min-h-[73px] min-w-0 items-center gap-6 max-[800px]:min-h-0 max-[600px]:flex-wrap max-[600px]:gap-2">
      <span className={`flex min-h-[73px] shrink-0 ${sectionTitle || (leader && activeSection !== 'home') ? 'w-auto' : 'w-[97px]'} items-center border-0 border-b-[3px] border-solid border-(--ds-text) text-xl font-bold max-[800px]:min-h-10`}>{sectionTitle ?? (activeSection === 'home' ? 'My Portal' : activeSection === 'tasks' ? '업무' : activeSection === 'documents' ? '문서' : activeSection === 'organization' ? '권한 관리' : '설정')}</span>
      <Select className="workspace-business min-w-0 w-[224px] max-w-[calc(100vw-120px)] [&_.ant-select-selector]:bg-transparent!" aria-label="사업 선택" value={businessId} options={businesses} onChange={onBusinessChange} disabled={!onBusinessChange || !businesses.length} placeholder="배정된 사업 없음" prefix={<img src={leader && resolvedMode === 'dark' ? businessDark : businessIcon} alt="" />} suffixIcon={<img src={down} alt="" />} />
    </div>
    <div className="flex shrink-0 items-center gap-4">
      <button type="button" aria-label={resolvedMode === 'dark' ? '라이트 모드로 전환' : '다크 모드로 전환'} onClick={() => setMode(resolvedMode === 'dark' ? 'light' : 'dark')} className="flex size-[42px] items-center justify-center rounded-full border border-solid border-(--ds-border) bg-transparent p-0"><img src={resolvedMode === 'dark' ? moonDark : moonLight} alt="" /></button>
      <AccountControls key={`${businessId}:${roleId}`} userName={userName} organizationName={organizationName} roles={roles} roleId={roleId} onRoleChange={onRoleChange} menuItems={menuItems} onMenuChange={onMenuChange} onLogout={onLogout} notificationItems={notificationItems} data={accountData} /></div>
  </header>;
}
