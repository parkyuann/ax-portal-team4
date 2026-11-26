import { useState } from 'react';
import type { AuthContext } from '../../auth/types.ts';
import settingsStickers from './assets/settings-stickers.webp';
import { AdminSettingsExport } from './AdminSettingsExport.tsx';
import { AdminTokenList } from './AdminTokenList.tsx';
import { FeedbackState } from '../../../shared/design-system/index.ts';
import { AdminHolidays } from './AdminHolidays.tsx';
import { WorkspaceSettings } from '../../workspace/WorkspaceSettings.tsx';

const settings = [
  {
    key: 'holidays',
    crop: 'h-[174.95%] w-[343.8%] -left-[14.15%] -top-[34.52%]',
    label: '공휴일·휴무일',
    description: '공휴일과 수동 휴무일로 영업일 마감 규칙을 관리합니다.',
  },
  {
    key: 'tokens',
    crop: 'h-[174.95%] w-[343.8%] -left-[124.31%] -top-[32.38%]',
    label: 'API 서비스 토큰 목록',
    description: '허용 사업별 읽기 전용 토큰을 관리합니다.',
  },
  {
    key: 'backup',
    crop: 'h-[174.95%] w-[343.8%] -left-[240.07%] -top-[34.16%]',
    label: '백업·복원',
    description: '설정을 내보내고 가져올 파일의 변경 내용을 확인합니다.',
  },
];

function SettingIcon({ crop, compact = false }: { crop: string; compact?: boolean }) {
  return (
    <span
      className={
        'grid shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface) ' + (compact ? 'size-9' : 'size-14')
      }
    >
      <span
        className={
          compact ? 'relative block h-[23px] w-6 overflow-hidden' : 'relative block h-[33px] w-[34px] overflow-hidden'
        }
      >
        <img src={settingsStickers} alt="" className={'absolute max-w-none ' + crop} />
      </span>
    </span>
  );
}

export function AdminEnvironment({
  session,
  onResetChat,
  onLogout,
}: {
  session: AuthContext;
  onResetChat: () => void;
  onLogout?: () => void;
}) {
  const [tab, setTab] = useState<(typeof settings)[number]>();
  if (!tab)
    return (
      <WorkspaceSettings
        role="ADMIN"
        session={session}
        businessName=""
        onResetChat={onResetChat}
        onLogout={onLogout}
        managementActions={
          <div className="grid min-w-0 grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {settings.map((item) => (
              <button
                key={item.key}
                type="button"
                onClick={() => setTab(item)}
                className="flex min-h-24 min-w-0 items-start gap-3 rounded-xl border-0 bg-(--ds-workspaceSurface) p-4 shadow-(--ds-shadow) text-left text-(--ds-text) hover:bg-(--ds-subtle) focus-visible:outline-2 focus-visible:outline-(--ds-focus)"
              >
                <SettingIcon crop={item.crop} />
                <span className="flex-1">
                  <strong>{item.label}</strong>
                  <span className="mt-2 block text-xs">{item.description}</span>
                </span>
                <span aria-hidden="true">›</span>
              </button>
            ))}
          </div>
        }
      />
    );

  return (
    <div
      className={`px-14 pt-12 pb-8 max-[1100px]:px-8 max-[1100px]:py-8 max-sm:px-5 max-sm:py-5 ${tab.key === 'backup' ? 'pb-28!' : ''}`}
    >
      <div className="mx-auto grid max-w-[1664px] items-start gap-5 lg:grid-cols-[minmax(190px,272px)_minmax(0,1fr)] lg:gap-9">
        <nav aria-label="설정 메뉴" className="grid gap-3">
          {settings.map((item) => (
            <button
              key={item.key}
              type="button"
              aria-current={tab === item ? 'page' : undefined}
              onClick={() => setTab(item)}
              className="flex min-h-[52px] items-center gap-3 rounded-xl border-0 bg-transparent px-3 py-2 max-lg:hidden text-left font-semibold text-(--ds-text) hover:bg-(--ds-workspaceSurface) aria-[current=page]:bg-(--ds-workspaceSurface) aria-[current=page]:shadow-sm"
            >
              <SettingIcon crop={item.crop} compact />
              <span className="flex-1">{item.label}</span>
              {tab === item && <span aria-hidden="true">›</span>}
            </button>
          ))}
          <button
            type="button"
            className="border-0 bg-transparent px-4 py-2 text-left text-(--ds-secondary)"
            onClick={() => setTab(undefined)}
          >
            ‹ 설정 홈
          </button>
        </nav>
        <section className="grid min-w-0 gap-5">
          <header>
            <h1 className="m-0 text-[28px] font-bold">{tab.label}</h1>
            <p className="mb-0 mt-2 text-sm text-(--ds-secondary)">{tab.description}</p>
          </header>
          {tab.key === 'tokens' ? (
            <AdminTokenList
              businessId={session.activeBusinessId ?? ''}
              businesses={session.availableBusinesses ?? []}
            />
          ) : tab.key === 'backup' && session.activeBusinessId ? (
            <AdminSettingsExport businessId={session.activeBusinessId} businesses={session.availableBusinesses} />
          ) : tab.key !== 'holidays' ? (
            <FeedbackState state="empty" title="표시할 설정 내역이 없습니다." />
          ) : (
            <AdminHolidays />
          )}
        </section>
      </div>
    </div>
  );
}
