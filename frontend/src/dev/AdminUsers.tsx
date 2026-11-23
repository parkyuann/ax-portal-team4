import { useEffect, useState } from 'react';
import { Alert, Button, Card, Form, Input, Modal, Select, Table, Tag } from 'antd';
import { request } from '../features/auth/authApi.ts';
import { leaderApi } from '../features/leader/leaderApi.ts';
import type { Lookup, Page, UserDto } from '../features/leader/leaderApi.ts';
import { MemberApprovalSummary, MemberDirectoryHeader } from '../features/leader/LeaderMemberViews.tsx';
import { LeaderAvatar } from '../features/leader/leaderView.tsx';
import { reportCard, reportTable } from './ReportLayout.tsx';
import { FeedbackState } from '../shared/design-system/index.ts';

const labels = { ASSIGNEE: '담당자', LEADER: '리더', ADMIN: '관리자', VIEWER: '열람 전용' };
type Fields = { orgUnitId: string; areaIds: string[]; role: 'ASSIGNEE' | 'LEADER' };
const pageSize = 6;

export function AdminUsers({ businessId, approvals, onNavigate }: { businessId: string; approvals: boolean; onNavigate: (menu: string) => void }) {
  const [query, setQuery] = useState('');
  const [roleFilter, setRoleFilter] = useState<keyof typeof labels>();
  const [pendingCount, setPendingCount] = useState<number>();
  const [org, setOrg] = useState<string>();
  const [page, setPage] = useState(1);
  const [result, setResult] = useState<Page<UserDto>>();
  const [lookups, setLookups] = useState<{ orgs: Lookup[]; areas: Lookup[] }>();
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [selected, setSelected] = useState<UserDto>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const retry = () => reload(value => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError(false);
    setResult(undefined);
    Promise.all([
      leaderApi.users({ status: approvals ? 'PENDING' : 'ACTIVE', q: query, orgUnitId: org, page, size: pageSize }, controller.signal),
      leaderApi.lookups('org-units', businessId, controller.signal),
      leaderApi.lookups('areas', businessId, controller.signal),
    ]).then(([users, orgs, areas]) => {
      if (controller.signal.aborted) return;
      if (page > 1 && !users.items.length && users.totalPages < page) {
        setPage(Math.max(1, users.totalPages));
        return;
      }
      setResult(users);
      setLookups({ orgs: orgs.items, areas: areas.items });
    }).catch(() => { if (!controller.signal.aborted) setLoadError(true); });
    return () => controller.abort();
  }, [approvals, businessId, query, org, page, revision]);

  useEffect(() => {
    const controller = new AbortController();
    void leaderApi.users({ status: 'PENDING', page: 1, size: 1 }, controller.signal).then(data => {
      if (!controller.signal.aborted) setPendingCount(data.totalElements);
    }).catch(() => {});
    return () => controller.abort();
  }, [businessId, revision]);

  async function save(fields: Fields) {
    if (!selected || busy) return;
    setBusy(true);
    setError('');
    try {
      if (approvals) {
        await leaderApi.approve(selected.id, {
          orgUnitId: fields.orgUnitId, areaIds: fields.areaIds,
          roles: [{ role: fields.role, scopeType: 'ORG_UNIT', scopeId: fields.orgUnitId }],
          version: selected.version,
        });
      } else {
        await request('/admin/users/' + encodeURIComponent(selected.id), {
          method: 'PATCH', body: { areaIds: fields.areaIds, version: selected.version },
        });
      }
      setSelected(undefined);
      setNotice(approvals ? '승인이 완료되었습니다.' : '접근 영역을 저장했습니다.');
      retry();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '저장에 실패했습니다.');
      retry();
    } finally {
      setBusy(false);
    }
  }

  const options = (items?: Lookup[]) => items?.filter(item => item.active).map(item => ({ value: item.id, label: item.name })) ?? [];
  const areaName = (id: string) => lookups?.areas.find(item => item.id === id)?.name ?? id;

  const selectedForm = selected && <Form<Fields> key={selected.id} layout="vertical"
    initialValues={{ orgUnitId: selected.orgUnitId, areaIds: selected.areaIds }} onFinish={save} disabled={busy}>
    <div className="mb-4 grid gap-1 rounded-md bg-(--ds-brandTint) p-3"><strong>{selected.name}</strong><span className="text-xs text-(--ds-secondary)">{selected.email}</span></div>
    {error && <Alert className="mb-4" type="error" title={error} showIcon />}
    {approvals ? <>
      <Form.Item label="소속 조직" name="orgUnitId" rules={[{ required: true }]}><Select options={options(lookups?.orgs)} /></Form.Item>
      <Form.Item label="부여 역할" name="role" rules={[{ required: true }]}><Select options={[{ value: 'ASSIGNEE', label: '담당자' }, { value: 'LEADER', label: '리더 · 조직 단위' }]} /></Form.Item>
    </> : <>
      <Form.Item label="소속 조직"><Input readOnly value={lookups?.orgs.find(item => item.id === selected.orgUnitId)?.name ?? '—'} /></Form.Item>
      <Form.Item label="부여 역할">{selected.roles.map(item => <Tag key={item.id}>{labels[item.role]}</Tag>)}</Form.Item>
    </>}
    <Form.Item label="접근 영역" name="areaIds" rules={approvals ? [{ type: 'array', required: true, min: 1 }] : []}><Select mode="multiple" options={options(lookups?.areas)} /></Form.Item>
    <div className="flex justify-end"><Button type="primary" htmlType="submit" loading={busy}>{approvals ? '승인' : '변경사항 저장'}</Button></div>
  </Form>;

  return <div className={'mx-auto grid gap-5 ' + (selected && !approvals ? 'max-w-[1640px]' : 'max-w-[1420px]')}>
    <MemberDirectoryHeader pending={approvals}>
      <Button type={approvals ? 'default' : 'primary'} onClick={() => onNavigate(approvals ? 'users' : 'approvals')}>{approvals ? '‹ 사용자 권한' : '가입 승인 대기 ' + (pendingCount ?? '—')}</Button>
    </MemberDirectoryHeader>
    {approvals && <MemberApprovalSummary count={pendingCount} />}
    <p className="m-0 rounded-md bg-(--ds-brandTint) p-3 text-[13px]">{approvals ? '신청자의 조직·영역과 부여할 역할을 확인한 뒤 승인하세요.' : '사용자의 역할과 조직·영역 접근 범위를 확인할 수 있습니다.'}</p>
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div className="flex flex-wrap gap-2">
        <Input.Search aria-label="사용자 검색" placeholder="이름 또는 이메일 검색" className="w-64 max-w-full" allowClear onSearch={value => { setQuery(value.trim()); setPage(1); }} />
        {!approvals && <><Select aria-label="조직" placeholder="전체 조직" className="min-w-36" value={org} options={options(lookups?.orgs)} allowClear onChange={value => { setOrg(value); setPage(1); setSelected(undefined); }} /><Select aria-label="역할 필터" title="현재 페이지 내 역할 필터" className="min-w-32" placeholder="역할 전체" allowClear value={roleFilter} onChange={setRoleFilter} options={Object.entries(labels).map(([value, label]) => ({ value, label }))} /></>}
      </div>
    </div>
    {notice && <Alert type="success" title={notice} showIcon />}
    <div className={selected && !approvals ? "grid min-w-0 items-start gap-5 xl:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)]" : "min-w-0"}>
    <Card title={approvals ? '가입 승인 대기' : '사용자 목록'} extra={result && '전체 ' + result.totalElements + '명'} className={reportCard}>
      {loadError ? <FeedbackState state="error" onRetry={retry} /> : <Table className={reportTable + " [&_.ant-table-tbody_td]:h-[84px]"} rowKey="id" loading={!result} dataSource={result?.items.filter(row => !roleFilter || row.roles.some(item => item.role === roleFilter))} rowClassName={row => row.id === selected?.id ? "[&>td]:bg-(--ds-subtle)!" : ""} scroll={{ x: 630 }}
        pagination={{ current: page, pageSize, total: result?.totalElements, onChange: setPage, showSizeChanger: false }} columns={[
          { title: approvals ? '신청자 / 계정' : '사용자 / 계정', render: (_, row) => <button type="button" className="flex w-full items-start gap-2 border-0 bg-transparent p-0 text-left text-(--ds-text)" onClick={() => { setSelected(row); setError(''); }}><LeaderAvatar /><span className="grid gap-1"><strong>{row.name}</strong><span className="text-xs text-(--ds-secondary)">{row.email}</span></span></button> },
          { title: '조직', render: (_, row) => lookups?.orgs.find(item => item.id === row.orgUnitId)?.name ?? '—' },
          { title: '영역', render: (_, row) => row.areaIds.map(areaName).join(' · ') || '—' },
          { title: '역할', render: (_, row) => row.roles.map(role => <Tag key={role.id}>{labels[role.role]}</Tag>) },
          ...(approvals ? [{ title: '신청 일시', render: () => '—' }, { title: '처리', render: (_: unknown, row: UserDto) => <div className="flex gap-2"><Button type="primary" size="small" onClick={() => { setSelected(row); setError(''); setNotice(''); }}>승인</Button><Button danger size="small" disabled title="가입 신청 버전이 제공되면 처리할 수 있습니다.">거절</Button></div> }] : []),
        ]} />}
    </Card>
      {selected && !approvals && <Card className={reportCard} title="권한 편집" extra={<Button size="small" disabled={busy} onClick={() => setSelected(undefined)}>닫기</Button>}>{selectedForm}</Card>}
    </div>
    <Modal title="가입 승인 검토" open={approvals && Boolean(selected)} width={483} centered footer={null} onCancel={() => { if (!busy) setSelected(undefined); }}>
      {approvals && selectedForm}
    </Modal>
  </div>;
}
