import { useEffect, useState } from 'react';
import { Table } from 'antd';
import { request } from '../features/auth/authApi.ts';
import type { Page } from '../features/leader/leaderApi.ts';
import { FeedbackState, StatusTag } from '../shared/design-system/index.ts';

export const apiClientsPath = '/admin/api-clients';
export interface ApiClient {
  id: string;
  name: string;
  scope: 'READ';
  businessIds: string[];
  createdBy: string;
  createdAt: string;
  lastUsedAt: string | null;
  revokedAt: string | null;
}

export function AdminTokenList({ businessId }: { businessId: string }) {
  const [result, setResult] = useState<Page<ApiClient>>();
  const [error, setError] = useState(false);
  const [revision, reload] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setError(false);
    request<Page<ApiClient>>(apiClientsPath + '?page=1&size=100', { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setResult(data); })
      .catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [revision]);

  if (error) return <FeedbackState state="error" onRetry={() => reload(value => value + 1)} />;
  return <Table<ApiClient> rowKey="id" loading={!result} dataSource={result?.items.filter(row => row.businessIds.includes(businessId))}
    pagination={{ pageSize: 5, showSizeChanger: false }} scroll={{ x: 540 }} columns={[
      { title: '토큰명', dataIndex: 'name' },
      { title: '권한', dataIndex: 'scope' },
      { title: '상태', render: (_, row) => <StatusTag tone={row.revokedAt ? 'info' : 'success'}>{row.revokedAt ? '폐기' : '활성'}</StatusTag> },
      { title: '최근 사용', render: (_, row) => row.lastUsedAt ? new Date(row.lastUsedAt).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' }) : '—' },
    ]} />;
}
