import { SettingsTransferPreview } from './SettingsTransferPreview.tsx';
import { useState } from 'react';
import { Tabs } from 'antd';
import { HolidayPreview } from './HolidayPreview.tsx';
import { ServiceTokenPreview } from './ServiceTokenPreview.tsx';
export function EnvironmentPreview({ businessId }: { businessId: string }) {
  const [tab, setTab] = useState('holidays');
  return <><Tabs activeKey={tab} onChange={setTab} items={[{ key: 'holidays', label: '공휴일·휴무일' }, { key: 'tokens', label: 'API 서비스 토큰' }, { key: 'backup', label: '설정 백업·복원' }]} />{tab === 'backup' ? <SettingsTransferPreview key={businessId} businessId={businessId} /> : tab === 'tokens' ? <ServiceTokenPreview key={businessId} businessId={businessId} /> : <HolidayPreview />}</>;
}
