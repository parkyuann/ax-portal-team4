import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Form, Input, Modal, Select, Table } from 'antd';
import { ApiError, request } from '../features/auth/authApi.ts';
import type { AuthContext } from '../features/auth/types.ts';
import type { Page } from '../features/leader/leaderApi.ts';
import { FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import './service-token-preview.css';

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

type IssueValues = { name: string; businessIds: string[] };
type IssueResponse = { client: ApiClient; token: string };
const pageSize = 10;
const dateLabel = (value: string | null) => value ? new Date(value).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' }) : '—';

function IssuedTokenModal({ token, onClose }: { token: string; onClose: () => void }) {
  const [copyStatus, setCopyStatus] = useState('');
  async function copyToken() {
    try {
      await navigator.clipboard.writeText(token);
      setCopyStatus('복사했습니다.');
    } catch {
      setCopyStatus('복사에 실패했습니다. 원문을 직접 선택해 복사해 주세요.');
    }
  }
  return <Modal open title="서비스 토큰 발급 완료" onCancel={onClose}
    mask={{ closable: false }} footer={<Button type="primary" onClick={onClose}>닫기</Button>}>
    <Alert type="warning" showIcon title="토큰 원문은 지금만 볼 수 있습니다. 창을 닫기 전에 복사해 안전한 곳에 보관해 주세요." />
    <Input.TextArea className="my-3" aria-label="서비스 토큰 원문" readOnly value={token} rows={2} />
    <Button onClick={() => void copyToken()}>원문 복사</Button>
    <p role="status">{copyStatus}</p>
  </Modal>;
}

function mutationError(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.status === 422) return '토큰명과 허용 사업을 확인해 주세요.';
    if (cause.status === 404) return '토큰을 찾을 수 없습니다. 목록을 다시 확인해 주세요.';
    return cause.message;
  }
  return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.';
}

export function AdminTokenList({ businessId, businesses }: { businessId: string; businesses: AuthContext['availableBusinesses'] }) {
  const [form] = Form.useForm<IssueValues>();
  const [result, setResult] = useState<Page<ApiClient>>();
  const [listError, setListError] = useState(false);
  const [page, setPage] = useState(1);
  const [revision, reload] = useState(0);
  const [token, setToken] = useState<string>();
  const [revoking, setRevoking] = useState<ApiClient>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const mutation = useRef<AbortController | null>(null);

  useEffect(() => () => mutation.current?.abort(), []);
  useEffect(() => {
    const controller = new AbortController();
    setResult(undefined);
    setListError(false);
    request<Page<ApiClient>>(`${apiClientsPath}?page=${page}&size=${pageSize}`, { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setResult(data); })
      .catch(() => { if (!controller.signal.aborted) setListError(true); });
    return () => controller.abort();
  }, [page, revision]);

  async function mutate(action: (signal: AbortSignal) => Promise<void>) {
    if (mutation.current) return;
    const controller = new AbortController();
    mutation.current = controller;
    setBusy(true);
    setError('');
    setNotice('');
    try {
      await action(controller.signal);
      if (!controller.signal.aborted) reload(value => value + 1);
    } catch (cause) {
      if (!controller.signal.aborted) setError(mutationError(cause));
    } finally {
      mutation.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  function issue({ name, businessIds }: IssueValues) {
    return mutate(async signal => {
      const issued = await request<IssueResponse>(apiClientsPath, { method: 'POST', body: { name: name.trim(), scope: 'READ', businessIds }, signal });
      if (signal.aborted) return;
      setToken(issued.token);
      setPage(1);
      form.resetFields();
    });
  }

  function revoke(row: ApiClient) {
    return mutate(async signal => {
      await request(`${apiClientsPath}/${encodeURIComponent(row.id)}`, { method: 'DELETE', signal });
      if (signal.aborted) return;
      setRevoking(undefined);
      setNotice('선택한 토큰을 폐기했습니다.');
    });
  }

  const names = new Map(businesses.map(business => [business.id, business.name]));
  return <div className="service-token-preview">
    <div className="service-token-columns">
      <Card title="서비스 토큰 목록">
        {notice && <Alert type="success" showIcon title={notice} />}
        {listError ? <FeedbackState state="error" title="토큰 목록을 불러오지 못했습니다." onRetry={() => reload(value => value + 1)} />
          : <Table<ApiClient> rowKey="id" loading={!result} dataSource={result?.items}
            pagination={{ current: page, pageSize, total: result?.totalElements, showSizeChanger: false, onChange: setPage }}
            scroll={{ x: 700 }} columns={[
              { title: '토큰명', dataIndex: 'name' },
              { title: '허용 사업', render: (_, row) => row.businessIds.map(id => names.get(id) ?? id).join(', ') },
              { title: '상태', render: (_, row) => <StatusTag tone={row.revokedAt ? 'info' : 'success'}>{row.revokedAt ? '폐기' : '활성'}</StatusTag> },
              { title: '발급 시각', render: (_, row) => dateLabel(row.createdAt) },
              { title: '최근 사용', render: (_, row) => dateLabel(row.lastUsedAt) },
              { title: '관리', render: (_, row) => <Button danger disabled={busy || Boolean(row.revokedAt)} onClick={() => { setError(''); setRevoking(row); }}>폐기</Button> },
            ]} />}
      </Card>
      <Card title="서비스 토큰 발급">
        {error && !revoking && <Alert type="error" showIcon title={error} />}
        <Form form={form} layout="vertical" initialValues={{ businessIds: names.has(businessId) ? [businessId] : [] }}
          disabled={busy || Boolean(token || revoking)} onFinish={values => void issue(values)}>
          <Form.Item name="name" label="토큰명" rules={[{ required: true, whitespace: true, message: '토큰명을 입력해 주세요.' }, { max: 200, message: '토큰명은 200자 이하여야 합니다.' }]}>
            <Input maxLength={200} />
          </Form.Item>
          <Form.Item name="businessIds" label="허용 사업" rules={[{ required: true, type: 'array', min: 1, message: '사업을 하나 이상 선택해 주세요.' }]}>
            <Select mode="multiple" options={businesses.map(({ id, name }) => ({ value: id, label: name }))} />
          </Form.Item>
          <p>권한 · READ (읽기 전용)</p>
          <Button type="primary" htmlType="submit" loading={busy && !revoking}>서비스 토큰 발급</Button>
        </Form>
      </Card>
    </div>
    {token && <IssuedTokenModal token={token} onClose={() => setToken(undefined)} />}
    {revoking && <Modal open title="서비스 토큰 폐기" okText="토큰 폐기" cancelText="취소"
      okButtonProps={{ danger: true }} confirmLoading={busy} closable={!busy} keyboard={!busy} mask={{ closable: false }}
      onCancel={() => { if (!mutation.current) { setRevoking(undefined); setError(''); } }}
      onOk={() => void revoke(revoking)}>
      <p><strong>{revoking.name}</strong> 토큰을 폐기하면 이 토큰을 사용하는 연동이 중단됩니다.</p>
      {error && <Alert type="error" showIcon title={error} />}
    </Modal>}
  </div>;
}
