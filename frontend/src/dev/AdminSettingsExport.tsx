import { useState } from 'react';
import { Alert, Button, Card, Select } from 'antd';
import { request } from '../features/auth/authApi.ts';
import { queryString } from '../features/leader/leaderApi.ts';

const kinds = [
  { value: 'templates', label: '할 일 템플릿' },
  { value: 'lists', label: '사업·조직·영역 기준 정보' },
  { value: 'settings', label: '시스템 설정값' },
  { value: 'intents', label: '질문 의도' },
  { value: 'qa', label: '질문·답변' },
];

export function AdminSettingsExport({ businessId }: { businessId: string }) {
  const [kind, setKind] = useState('settings');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function download() {
    setBusy(true);
    setError('');
    try {
      const bundle = await request('/admin/export?' + queryString({ kind, businessId }));
      const url = URL.createObjectURL(new Blob([JSON.stringify(bundle, null, 2)], { type: 'application/json' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = 'settings-' + kind + '.json';
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '설정 파일을 내려받지 못했습니다.');
    } finally {
      setBusy(false);
    }
  }

  return <Card title="설정 내보내기">
    <div className="flex flex-wrap items-center gap-3">
      <Select aria-label="내보낼 데이터" value={kind} options={kinds} onChange={setKind} disabled={busy} />
      <Button type="primary" loading={busy} onClick={() => void download()}>JSON 다운로드</Button>
    </div>
    {error && <Alert className="mt-4" type="error" showIcon title={error} />}
  </Card>;
}
