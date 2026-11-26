import { AccountControls } from './AccountControls.tsx';
import type { AccountMenuData } from './accountTypes.ts';
import type { Ref } from 'react';
import { Select } from 'antd';
import { useDesignSystem } from '../design-system/index.ts';
import lionFace from './assets/lion-face.png';
import businessIcon from './assets/business.svg';
import businessDark from './assets/business-dark.svg';
import moonLight from './assets/moon-light.svg';
import moonDark from './assets/moon-dark.svg';
import downLight from './assets/chevron-down-light.svg';
import downDark from './assets/chevron-down-dark.svg';

interface Option {
  value: string;
  label: string;
}
export function AssigneeHeader({
  userName,
  userEmail,
  businesses,
  businessId,
  onBusinessChange,
  roles,
  roleId,
  onRoleChange,
  activeSection,
  onLogout,
  leader = false,
  notificationUserId,
  notificationItems = [],
  accountData,
  organizationName,
  sectionTitle,
  railOpen,
  onToggleRail,
  openAccountInfo,
}: {
  sectionTitle?: string;
  railOpen?: boolean;
  openAccountInfo?: Ref<(trigger: HTMLButtonElement) => void>;
  onToggleRail?: () => void;
  notificationUserId?: string;
  accountData?: AccountMenuData;
  organizationName?: string;
  leader?: boolean;
  notificationItems?: { id: string; title: string }[];
  userName?: string;
  userEmail?: string;
  businesses: Option[];
  businessId?: string;
  onBusinessChange?: (id: string) => void;
  roles: Option[];
  roleId?: string;
  onRoleChange?: (id: string) => void;
  activeSection: string;
  onLogout?: () => void;
}) {
  const { resolvedMode, setMode } = useDesignSystem();
  const down = resolvedMode === 'dark' ? downDark : downLight;
  return (
    <header className="workspace-header flex min-h-[73px] items-center justify-between gap-6 border-0 border-b border-solid border-(--ds-border) ds-workspace-surface px-9 max-[1100px]:gap-3 max-[1100px]:px-4 min-[640px]:max-[1100px]:px-6 max-sm:grid max-sm:grid-cols-[minmax(0,1fr)_auto] max-sm:gap-x-2 max-sm:gap-y-1 max-sm:py-2">
      <div className="flex min-h-[73px] min-w-0 items-center gap-6 max-[1100px]:gap-2 max-sm:contents">
        <div className="flex min-w-0 items-center gap-1 max-sm:col-start-1 max-sm:row-start-1">
          {onToggleRail && (
            <button
              type="button"
              aria-label={railOpen ? '메뉴 접기' : '메뉴 펼치기'}
              aria-controls="workspace-rail"
              aria-expanded={railOpen}
              onClick={onToggleRail}
              className="hidden size-11 shrink-0 items-center justify-center rounded-md border-0 bg-transparent p-0 text-lg text-(--ds-text) hover:bg-(--ds-subtle) max-[1100px]:inline-flex sm:size-8"
            >
              <span aria-hidden="true">☰</span>
            </button>
          )}
          <span className="relative hidden size-8 shrink-0 overflow-hidden rounded-md bg-(--ds-subtle) max-sm:block">
            <img
              src={lionFace}
              alt=""
              className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none"
            />
          </span>
          <span
            className={`flex min-h-[73px] shrink-0 ${sectionTitle || (leader && activeSection !== 'home') ? 'w-auto' : 'w-[97px]'} items-center border-0 border-b-[3px] border-solid border-(--ds-text) text-xl font-bold max-[1100px]:w-auto max-[1100px]:text-base max-sm:min-h-11 max-sm:shrink max-sm:border-0 max-sm:text-sm max-sm:leading-tight`}
          >
            {sectionTitle ??
              (activeSection === 'home'
                ? 'My Portal'
                : activeSection === 'tasks'
                  ? '업무'
                  : activeSection === 'documents'
                    ? '문서'
                    : activeSection === 'organization'
                      ? '권한 관리'
                      : '설정')}
          </span>
        </div>
        <Select
          className="workspace-business min-w-0 w-[224px] max-w-full max-[1100px]:w-[min(28vw,224px)] max-sm:col-span-2 max-sm:row-start-2 max-sm:w-full [&_.ant-select-selector]:bg-transparent!"
          aria-label="사업 선택"
          value={businessId}
          options={businesses}
          onChange={onBusinessChange}
          disabled={!onBusinessChange || !businesses.length}
          placeholder="배정된 사업 없음"
          prefix={<img src={leader && resolvedMode === 'dark' ? businessDark : businessIcon} alt="" />}
          suffixIcon={<img src={down} alt="" />}
        />
      </div>
      <div className="flex shrink-0 items-center gap-4 max-[1100px]:gap-2 max-sm:col-start-2 max-sm:row-start-1">
        <button
          type="button"
          aria-label={resolvedMode === 'dark' ? '라이트 모드로 전환' : '다크 모드로 전환'}
          onClick={() => setMode(resolvedMode === 'dark' ? 'light' : 'dark')}
          className="flex size-[42px] items-center justify-center rounded-full border border-solid border-(--ds-border) bg-transparent p-0 max-sm:size-11"
        >
          <img src={resolvedMode === 'dark' ? moonDark : moonLight} alt="" />
        </button>
        <AccountControls
          notificationUserId={notificationUserId}
          openAccountInfo={openAccountInfo}
          key={JSON.stringify([notificationUserId, businessId, roleId])}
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
  );
}
