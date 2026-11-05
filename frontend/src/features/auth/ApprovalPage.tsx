import type { Application, AuthContext, AuthDialog, Organization } from './types.ts';
import { useEffect, useState } from 'react';
import { Alert, Button, Form, Input, Select } from 'antd';
import hourglass from '../../assets/auth/hourglass.svg';
import cross from '../../assets/auth/circle-x.svg';
import infoIcon from '../../assets/auth/info.svg';
import refreshIcon from '../../assets/auth/refresh.svg';
import chevron from '../../assets/auth/chevron-down.svg';
import { ApiError, authApi, getDestination } from './authApi.ts';
import { info } from './AuthLayout.tsx';
function formatDate(value?: string | null) {
  if (!value || Number.isNaN(new Date(value).getTime())) return '정보 확인 중';
  return new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(value));
}
function Detail({ label, value }: { label: string; value?: string | null }) {
  return <Form.Item label={label}><Input value={value || ''} readOnly placeholder="정보 확인 중" aria-label={label} /></Form.Item>;
}
export function ApprovalPage({ context, application, preview, busy, onRefresh, onInfo, notice, onSessionExpired }: { context: AuthContext; application: Application | null; preview: boolean; busy: boolean; onRefresh: () => void | Promise<void>; onInfo: (dialog: AuthDialog) => void; notice?: string; onSessionExpired: () => void }) {
  const user = context.user;
  const state = getDestination(context);
  const rejected = state === 'REJECTED';
  const pending = state === 'PENDING';
  const [organizations, setOrganizations] = useState<Organization[]>([]);
  const [orgLoading, setOrgLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [orgError, setOrgError] = useState('');
  const [orgAttempt, setOrgAttempt] = useState(0);
  const [form] = Form.useForm();
  useEffect(() => {
    if (!rejected) return;
    const controller = new AbortController();
    setOrgLoading(true);
    setOrgError('');
    if (preview) { setOrganizations([{ id: 'preview-org', name: '조직 단위 1' }]); setOrgLoading(false); return () => controller.abort(); }
    authApi.organizations(controller.signal).then((result) => {
      if (!Array.isArray(result?.items)) throw new Error('소속 조직 목록을 확인할 수 없습니다.');
      setOrganizations(result.items);
    }).catch((err) => { if (err.name !== 'AbortError') setOrgError(err.message); }).finally(() => { if (!controller.signal.aborted) setOrgLoading(false); });
    return () => controller.abort();
  }, [rejected, preview, orgAttempt]);
  async function reapply(values: { orgUnitId: string }) {
    if (submitting || !application) return;
    if (preview) { onInfo({ title: '개발용 미리보기', body: '실제 재신청은 전송하지 않습니다. 실제 API가 연결된 화면에서 진행해 주세요.' }); return; }
    setSubmitting(true); setError('');
    try {
      await authApi.config();
      await authApi.reapply({ orgUnitId: values.orgUnitId, version: application.version });
      await onRefresh();
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) { onSessionExpired(); return; }
      if (err instanceof ApiError && err.status === 409) { setError('가입 상태가 변경되었습니다. 상태를 다시 확인한 뒤 재신청해 주세요.'); }
      else setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
    } finally { setSubmitting(false); }
  }
  const title = pending ? '조직의 승인을 기다리고 있어요' : rejected ? '가입 신청이 승인되지 않았어요' : state === 'WORKSPACE' ? '가입 승인이 완료되었어요' : state === 'UNASSIGNED' ? '역할 배정을 기다리고 있어요' : '계정 이용이 중지되었어요';
  return <div className="approval-content">
    <div className="approval-heading"><h1>가입 신청 상태를 확인하세요</h1><p>로그인이 완료되었습니다. 조직의 승인 후 업무 공간을 이용할 수 있습니다.</p></div>
    <section className="approval-card" aria-labelledby="approval-title">
      <div className="status-heading"><span className={`status-tag ${rejected || state === 'INACTIVE' ? 'status-tag-danger' : ''}`}>{pending ? '승인 대기' : rejected ? '가입 거절' : state === 'WORKSPACE' ? '승인 완료' : state === 'UNASSIGNED' ? '역할 배정 대기' : '이용 중지'}</span><img src={rejected || state === 'INACTIVE' ? cross : hourglass} alt="" width="28" height="28" /></div>
      <h2 id="approval-title">{title}</h2>
      <p className="status-description">{pending ? '소속과 요청 역할을 확인 중입니다. 승인되면 포털 알림과 업무 공간에서 확인할 수 있습니다.' : rejected ? '아래 사유를 확인해 소속 정보를 수정하거나 관리자에게 문의해 주세요.' : state === 'WORKSPACE' ? '업무 공간을 이용할 수 있는 계정입니다. 업무 홈 화면은 후속 구현 예정입니다.' : state === 'UNASSIGNED' ? '업무 화면에 진입하려면 관리자의 역할 지정이 필요합니다.' : '관리자에게 계정 상태를 확인해 주세요.'}</p>
      {rejected ? <>
        <div className="rejection-reason"><strong>거절 사유</strong><p>{application?.rejectionReason || '거절 사유는 관리자에게 문의해 주세요.'}</p><small>처리 일시　{formatDate(application?.reviewedAt)}</small></div>
        <Form form={form} layout="vertical" size="middle" requiredMark={false} onFinish={reapply} className="reapply-form" initialValues={{ orgUnitId: application?.orgUnit?.id }}>
          <Form.Item label="재신청 소속" name="orgUnitId" rules={[{ required: true, message: '소속 조직을 선택해 주세요.' }]}>
            <Select placeholder="소속 조직을 선택하세요" loading={orgLoading} disabled={submitting || orgLoading || Boolean(orgError)} options={organizations.map((org) => ({ value: org.id, label: org.name }))} suffixIcon={<img src={chevron} alt="" width="16" height="16" />} notFoundContent="선택 가능한 조직이 없습니다" />
          </Form.Item>
          {orgError && <Alert title={orgError} type="error" showIcon action={<Button size="small" onClick={() => setOrgAttempt((value) => value + 1)}>다시 시도</Button>} />}
          {error && <Alert title={error} type="error" showIcon action={<Button size="small" onClick={onRefresh} loading={busy}>상태 확인</Button>} />}
          <p className="fine-print">재신청해도 이전 신청 및 처리 이력은 유지됩니다.</p>
          <div className="status-actions"><Button type="primary" htmlType="submit" loading={submitting} disabled={busy || orgLoading || Boolean(orgError) || !organizations.length || !application}>정보 수정 후 재신청</Button><Button onClick={() => onInfo(info.support)}>관리자에게 문의</Button></div>
        </Form>
      </> : <>
        <Form component="div" layout="vertical" size="middle" requiredMark={false} className="application-details"><Detail label="이름" value={user.name} /><Detail label="메일 주소" value={user.email} /><Detail label="소속 조직" value={application?.orgUnit?.name} /><Detail label="요청 역할" value={application?.requestedRole === 'ASSIGNEE' ? '담당자' : undefined} /></Form>
        <p className="fine-print">신청 일시　{formatDate(application?.appliedAt)}</p>
        {state !== 'WORKSPACE' && <div className="approval-note"><img src={infoIcon} alt="" width="18" height="18" /><p>아직 업무 데이터에 접근할 수 없습니다.</p></div>}
      </>}
      {!rejected && <div className="status-actions">
        <Button type="primary" loading={busy} onClick={onRefresh} icon={<img src={refreshIcon} alt="" width="16" height="16" />}>상태 새로고침</Button>
        <Button onClick={() => onInfo(info.support)}>관리자에게 문의</Button>
      </div>}
      {notice && <p className="refresh-status" role="status">{notice}</p>}
    </section>
    <button className="contact-link" onClick={() => onInfo(info.support)}>가입 관련 문의 · 관리자에게 문의</button>
  </div>;
}
