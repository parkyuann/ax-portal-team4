import { useState } from 'react';
import type { AuthContext } from '../features/auth/types.ts';
import settingsStickers from './admin-home-assets/settings-stickers.png';
import { AdminSettingsExport } from './AdminSettingsExport.tsx';
import { AdminTokenList } from './AdminTokenList.tsx';
import { FeedbackState } from '../shared/design-system/index.ts';
import { AdminHolidays } from './AdminHolidays.tsx';
import { HolidayPreview } from './HolidayPreview.tsx';
import { ServiceTokenPreview } from './ServiceTokenPreview.tsx';
import { SettingsTransferPreview } from './SettingsTransferPreview.tsx';

const settings = [
  { key: 'holidays', crop: 'h-[174.95%] w-[343.8%] -left-[14.15%] -top-[34.52%]', label: '공휴일·휴무일', description: '공휴일과 수동 휴무일로 영업일 마감 규칙을 관리합니다.' },
  { key: 'tokens', crop: 'h-[174.95%] w-[343.8%] -left-[124.31%] -top-[32.38%]', label: 'API 서비스 토큰 목록', description: '허용 사업별 읽기 전용 토큰을 관리합니다.' },
  { key: 'backup', crop: 'h-[174.95%] w-[343.8%] -left-[240.07%] -top-[34.16%]', label: '백업·복원', description: '설정을 내보내고 가져올 파일의 변경 내용을 확인합니다.' },
];

function SettingIcon({ crop, compact = false }: { crop: string; compact?: boolean }) {
  return <span className={'grid shrink-0 place-items-center rounded-lg bg-(--ds-primaryBg) ' + (compact ? 'size-9' : 'size-14')}>
    <span className={compact ? 'relative block h-[23px] w-6 overflow-hidden' : 'relative block h-[33px] w-[34px] overflow-hidden'}>
      <img src={settingsStickers} alt="" className={'absolute max-w-none ' + crop} />
    </span>
  </span>;
}

export function EnvironmentPreview({ businessId, session, mockBusinessId }: { mockBusinessId?: string; businessId: string; session?: AuthContext | null }) {
  const [tab, setTab] = useState<string>();
  const live = Boolean(session);
  if (!tab) return <div className="mx-auto grid max-w-[1664px] gap-9">
    <section className="flex min-h-32 flex-col justify-center gap-2 rounded-md bg-(--ds-primaryBg) px-4 py-6">
      <h1 className="m-0 text-[28px] font-bold">설정</h1>
      <p className="mb-0 mt-3 text-sm">서비스 토큰 · 마감 규칙 관리</p>
    </section>
    <div className="grid gap-5 lg:grid-cols-3 xl:gap-9">
      {settings.map(item => <button key={item.key} type="button" onClick={() => setTab(item.key)}
        className="flex items-center gap-3 rounded-xl border-0 bg-(--ds-overlay) p-5 text-left text-(--ds-text) shadow-sm hover:border-(--ds-brand) focus-visible:outline-2 focus-visible:outline-(--ds-focus)">
        <SettingIcon crop={item.crop} /><span className="flex-1"><strong>{item.label}</strong><span className="mt-2 block text-xs">{item.description}</span></span>
        <span aria-hidden="true">›</span>
      </button>)}
    </div>
  </div>;

  return <div className="grid items-start gap-6 lg:grid-cols-[minmax(190px,270px)_minmax(0,1fr)]">
    <nav aria-label="설정 메뉴" className="grid gap-2">
      {settings.map(item => <button key={item.key} type="button" aria-current={tab === item.key ? 'page' : undefined}
        onClick={() => setTab(item.key)} className="flex items-center gap-3 rounded-xl border-0 bg-transparent px-3 py-2 text-left font-semibold text-(--ds-text) hover:bg-(--ds-overlay) aria-[current=page]:bg-(--ds-overlay)"><SettingIcon crop={item.crop} compact /><span>{item.label}</span></button>)}
      <button type="button" className="border-0 bg-transparent px-4 py-2 text-left text-(--ds-secondary)" onClick={() => setTab(undefined)}>‹ 설정 홈</button>
    </nav>
    <section className="grid min-w-0 gap-5">
      <header>
        <h1 className="m-0 text-[28px] font-bold">{settings.find(item => item.key === tab)?.label}</h1>
        <p className="mt-2 text-sm text-(--ds-secondary)">{settings.find(item => item.key === tab)?.description}</p>
      </header>
      {tab === 'tokens' && session ? <AdminTokenList businessId={session.activeBusinessId ?? ''} businesses={session.availableBusinesses ?? []} />
        : tab === 'backup' && mockBusinessId ? <AdminSettingsExport businessId={mockBusinessId} />
        : live && tab !== 'holidays' ? <FeedbackState state="empty" title="표시할 설정 내역이 없습니다." />
        : tab === 'tokens' ? <ServiceTokenPreview businessId={businessId} />
        : tab === 'backup' ? <SettingsTransferPreview businessId={businessId} />
        : live ? <AdminHolidays /> : <HolidayPreview />}
    </section>
  </div>;
}
