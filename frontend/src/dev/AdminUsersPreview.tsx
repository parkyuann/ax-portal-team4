import { useState } from 'react';
import { Alert, Button, Card, Descriptions, Form, Input, Select, Statistic, Table, Tag } from 'antd';
import { areas, organizations } from '../features/courses/courseWrite.ts';
import { FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';

const roleLabels = {
  ASSIGNEE: '담당자', ORG_LEADER: '리더 · 조직 단위', AREA_LEADER: '리더 · 영역', ADMIN: '관리자', VIEWER: '열람 전용',
};
type Role = keyof typeof roleLabels;
type Scope = { roles: Role[]; orgUnitId: string; areaIds: string[]; viewerScope?: 'ALL' | 'ORG' };
type User = {
  id: string; name: string; email: string; requestedRole: Role; requestedOrg: string;
  requestedAt: string; status: 'PENDING' | 'ACTIVE' | 'REJECTED';
  scope?: Scope; rejectionReason?: string; version: number;
};
type Change = { id: string; name: string; action: string; at: string; createdAt?: string; targetId?: string; reason?: string };
type Snapshot = { users: User[]; history: Change[] };
const roleOptions = Object.entries(roleLabels).map(([value, label]) => ({ value, label }));
const seedUsers: User[] = (['ASSIGNEE', 'AREA_LEADER', 'VIEWER', 'ASSIGNEE'] as const).map((role, index) => ({
  id: 'user-' + (index + 1), name: '예시 사용자 ' + (index + 1), email: 'user' + (index + 1) + '@example.com',
  requestedRole: role, requestedOrg: 'org-' + (index % 2 + 1), requestedAt: '2026-11-05 09:0' + (9 - index),
  status: index === 3 ? 'ACTIVE' : 'PENDING', version: 1,
  scope: index === 3 ? { roles: ['ASSIGNEE'], orgUnitId: 'org-2', areaIds: ['area-1'] } : undefined,
}));

function readSnapshot(key: string, fallback: Snapshot): Snapshot {
  const value = sessionStorage.getItem(key);
  return value ? JSON.parse(value) as Snapshot : fallback;
}

export function AdminUsersPreview({ businessId, approvals }: { businessId: string; approvals: boolean }) {
  const key = 'itlab.admin-users-preview.v1.' + businessId;
  const fallback: Snapshot = { users: businessId === 'business-1' ? seedUsers : [], history: [] };
  const [snapshot, setSnapshot] = useState(() => {
    try { return readSnapshot(key, fallback); } catch { return fallback; }
  });
  const { scenario, retry } = usePreviewLoadState('listState');
  const [query, setQuery] = useState('');
  const [org, setOrg] = useState<string>();
  const [role, setRole] = useState<Role>();
  const [selection, setSelection] = useState<{ user: User; action: 'approve' | 'reject' | 'edit' }>();
  const [showHistory, setShowHistory] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [failOnce, setFailOnce] = useState(() => new URLSearchParams(location.search).get('userSave') === 'error');
  const pending = snapshot.users.filter(user => user.status === 'PENDING');
  const records = scenario === 'empty' ? [] : (approvals ? pending : snapshot.users.filter(user => user.status === 'ACTIVE'));
  const filtered = records.filter(user =>
    (user.name + ' ' + user.email).toLowerCase().includes(query.trim().toLowerCase()) &&
    (!org || (approvals ? user.requestedOrg : user.scope?.orgUnitId) === org) &&
    (!role || (approvals ? user.requestedRole === role : user.scope?.roles.includes(role))));
  const history = snapshot.history.filter(item => approvals ? item.action !== '권한 변경' : item.action === '권한 변경');

  function select(user: User, action: 'approve' | 'reject' | 'edit') {
    setNotice('');
    setError('');
    setSelection({ user, action });
  }

  function save(values: { scope?: Scope; reason?: string }) {
    if (!selection) return;
    setError('');
    if (failOnce) {
      setFailOnce(false);
      setError('저장하지 못했습니다. 입력 내용을 유지했습니다. 다시 시도해 주세요.');
      return;
    }
    const { user, action } = selection;
    try {
      const current = readSnapshot(key, fallback);
      const latest = current.users.find(item => item.id === user.id);
      const expectedStatus = action === 'edit' ? 'ACTIVE' : 'PENDING';
      if (!latest || latest.status !== expectedStatus || latest.version !== user.version) {
        setSnapshot(current);
        setSelection(undefined);
        setError('다른 처리 결과가 반영됐습니다. 목록에서 사용자를 다시 선택해 주세요.');
        return;
      }
      const reason = values.reason?.trim();
      const updated: User = {
        ...latest, version: latest.version + 1,
        status: action === 'reject' ? 'REJECTED' : 'ACTIVE',
        scope: action === 'reject' ? undefined : values.scope,
        rejectionReason: action === 'reject' ? reason : undefined,
      };
      const change: Change = {
        id: crypto.randomUUID(), name: user.name, reason, createdAt: new Date().toISOString(), targetId: user.id,
        action: action === 'approve' ? '승인' : action === 'reject' ? '거절' : '권한 변경',
        at: new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', dateStyle: 'short', timeStyle: 'short' }).format(),
      };
      sessionStorage.setItem(key, JSON.stringify({
        users: current.users.map(item => item.id === updated.id ? updated : item),
        history: [change, ...current.history],
      }));
      setSnapshot(readSnapshot(key, fallback));
      setSelection(undefined);
      setNotice(change.action + ' 결과를 저장하고 목록을 다시 조회했습니다.');
    } catch {
      setError('목업 저장소에 저장하지 못했습니다. 다시 시도해 주세요.');
    }
  }

  if (scenario === 'loading' || scenario === 'error') return <Card><FeedbackState state={scenario} onRetry={retry} /></Card>;

  return <div className="grid gap-4">
    {approvals && <div className="grid gap-3 min-[1051px]:grid-cols-3">
      <Card><Statistic title="가입 승인 대기" value={records.length} /></Card>
      <Card><Statistic title="목업 승인" value={scenario === 'empty' ? 0 : history.filter(item => item.action === '승인').length} /></Card>
      <Card><Statistic title="목업 거절" value={scenario === 'empty' ? 0 : history.filter(item => item.action === '거절').length} /></Card>
    </div>}
    <Alert showIcon type="info" title={approvals ? '신청자의 소속과 요청 역할을 확인한 뒤 처리하세요.' : '사용자에게 여러 역할을 부여하고 조직과 접근 영역을 설정할 수 있습니다.'} />
    {notice && <Alert showIcon type="success" title={notice} />}
    {error && <Alert showIcon type="error" title={error} />}
    <Card title={approvals ? '가입 승인 대기 목록' : '사용자 목록'} extra={
      <Button onClick={() => setShowHistory(value => !value)}>{showHistory ? '이력 닫기' : '처리 이력 보기'}</Button>
    }>
      <div className="mb-4 flex flex-wrap gap-2">
        <Input.Search aria-label="이름 또는 이메일 검색" placeholder="이름 또는 이메일 검색" className="max-w-64" allowClear value={query} onChange={event => setQuery(event.target.value)} />
        <Select aria-label="소속 조직" placeholder="전체 조직" className="min-w-32" allowClear value={org} onChange={setOrg} options={organizations} />
        <Select aria-label="역할 필터" placeholder="전체 역할" className="min-w-36" allowClear value={role} onChange={setRole} options={roleOptions} />
      </div>
      <Table rowKey="id" dataSource={filtered} scroll={{ x: 680 }} pagination={{ pageSize: 10 }}
        locale={{ emptyText: <FeedbackState state="empty" title={approvals ? '검토할 가입 신청이 없습니다.' : '표시할 사용자가 없습니다.'} /> }}
        columns={[
          { title: approvals ? '신청자 / 계정' : '사용자 / 계정', render: (_, user) => <><strong>{user.name}</strong><div className="ds-muted">{user.email}</div></> },
          { title: '소속 조직', render: (_, user) => organizations.find(item => item.value === (approvals ? user.requestedOrg : user.scope?.orgUnitId))?.label },
          { title: approvals ? '요청 역할' : '부여 역할', render: (_, user) => (approvals ? [user.requestedRole] : user.scope?.roles ?? []).map(value => <Tag key={value}>{roleLabels[value]}</Tag>) },
          ...(approvals ? [{ title: '신청 일시', dataIndex: 'requestedAt' }] : []),
          { title: '처리', render: (_, user) => approvals ? <div className="flex gap-2">
            <Button type="primary" onClick={() => select(user, 'approve')}>상세·승인</Button>
            <Button danger onClick={() => select(user, 'reject')}>거절</Button>
          </div> : <Button onClick={() => select(user, 'edit')}>권한 편집</Button> },
        ]} />
    </Card>
    {selection && <UserEditor key={selection.user.id + selection.action} {...selection}
      onCancel={() => { setSelection(undefined); setError(''); }} onSave={save} />}
    {showHistory && <Card title="처리 이력">
      <Table dataSource={scenario === 'empty' ? [] : history} rowKey="id" pagination={{ pageSize: 10 }} columns={[
        { title: '사용자', dataIndex: 'name' }, { title: '처리', dataIndex: 'action' },
        { title: '처리 시각 (KST)', dataIndex: 'at' }, { title: '사유', dataIndex: 'reason' },
      ]} />
    </Card>}
  </div>;
}

function UserEditor({ user, action, onCancel, onSave }: {
  user: User; action: 'approve' | 'reject' | 'edit'; onCancel: () => void;
  onSave: (values: { scope?: Scope; reason?: string }) => void;
}) {
  const [form] = Form.useForm<{ scope: Scope; reason?: string }>();
  const roles = Form.useWatch(['scope', 'roles'], form) as Role[] | undefined;
  return <Card title={action === 'edit' ? '권한 편집' : '신청 상세'} extra={<Button onClick={onCancel}>닫기</Button>}>
    <Descriptions className="mb-4" column={{ xs: 1, sm: 2 }} items={[
      { key: 'name', label: '이름', children: user.name },
      { key: 'email', label: '이메일', children: user.email },
      { key: 'org', label: '신청 조직', children: organizations.find(item => item.value === user.requestedOrg)?.label },
      { key: 'role', label: '요청 역할', children: roleLabels[user.requestedRole] },
      { key: 'at', label: '신청 시각 (KST)', children: user.requestedAt },
    ]} />
    <Form form={form} layout="vertical" initialValues={{
      scope: user.scope
        ? { ...user.scope, viewerScope: user.scope.viewerScope ?? 'ORG' }
        : { roles: [user.requestedRole], orgUnitId: user.requestedOrg, areaIds: [], viewerScope: 'ORG' },
    }} onFinish={({ scope, reason }) => {
      onSave(action === 'reject' ? { reason } : {
        scope: { ...scope, viewerScope: scope.roles.includes('VIEWER') ? scope.viewerScope : undefined }, reason,
      });
    }}>
      {action !== 'reject' && <>
        <Form.Item name={['scope', 'orgUnitId']} label="소속 조직" rules={[{ required: true }]}><Select options={organizations} /></Form.Item>
        <Form.Item name={['scope', 'roles']} label="부여 역할" rules={[{ type: 'array', required: true, min: 1, message: '역할을 하나 이상 선택해 주세요.' }]}>
          <Select mode="multiple" options={roleOptions} />
        </Form.Item>
        <Form.Item name={['scope', 'areaIds']} label="접근 영역" dependencies={[['scope', 'roles']]}
          rules={[({ getFieldValue }) => ({
            validator: async (_, value: string[] | undefined) => {
              const selectedRoles = getFieldValue(['scope', 'roles']) as Role[] | undefined;
              if (selectedRoles?.some(role => role === 'ASSIGNEE' || role === 'AREA_LEADER') && !value?.length) {
                throw new Error('담당자 또는 영역 리더의 접근 영역을 선택해 주세요.');
              }
            },
          })]}>
          <Select mode="multiple" options={areas} />
        </Form.Item>
        {roles?.includes('VIEWER') && <Form.Item name={['scope', 'viewerScope']} label="열람 범위" rules={[{ required: true }]}>
          <Select options={[{ value: 'ORG', label: '선택한 조직 단위' }, { value: 'ALL', label: '전체' }]} />
        </Form.Item>}
      </>}
      {action !== 'approve' && <Form.Item name="reason" label={action === 'reject' ? '거절 사유' : '변경 사유'}
        rules={[{ required: action === 'reject', whitespace: action === 'reject', message: '거절 사유를 입력해 주세요.' }, { max: 2000 }]}>
        <Input.TextArea rows={3} maxLength={2000} showCount />
      </Form.Item>}
      <Button type="primary" danger={action === 'reject'} htmlType="submit">
        {action === 'approve' ? '승인' : action === 'reject' ? '사유 저장 후 거절' : '권한 저장'}
      </Button>
    </Form>
  </Card>;
}
