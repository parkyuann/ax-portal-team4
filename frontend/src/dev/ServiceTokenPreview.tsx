import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Form, Input, Modal, Select, Table } from 'antd';
import { FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { issueToken, maskedToken, readTokens, revokeToken } from './serviceTokenMock.ts';
import type { ServiceToken } from './serviceTokenMock.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import './service-token-preview.css';

const businesses = [{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }];
const scopeLabel = (row: ServiceToken) => `${row.businessIds.map(id => businesses.find(b => b.value === id)?.label).join(', ')} / ${row.organization} / ${row.area}`;
const dateLabel = (value: string | null) => value ? new Date(value).toLocaleString('ko-KR') : '사용 기록 없음';

function IssuedTokenModal({ row, onClose }: { row: ServiceToken; onClose: () => void }) {
  const [raw] = useState(() => `MOCK_ONLY_NOT_VALID_FOR_AUTH_${crypto.randomUUID()}`);
  const [confirmed, setConfirmed] = useState(false);
  const [copyState, setCopyState] = useState('');
  const [copying, setCopying] = useState(false);
  const copyLock = useRef(false);
  return <Modal open title="서비스 토큰 발급 완료" closable={false} keyboard={false} mask={{ closable: false }} footer={<Button type="primary" disabled={!confirmed || copying} onClick={onClose}>보관 확인 · 닫기</Button>}>
    <p>{row.name} · {scopeLabel(row)}</p><p>READ · {row.createdBy} · {dateLabel(row.createdAt)}</p>
    <Alert type="warning" showIcon title="실제 인증이 불가능한 가짜 예시입니다. 원문은 이번 모달에서만 표시되며 닫은 뒤 다시 조회할 수 없습니다." />
    <Input.TextArea aria-label="최초 공개 토큰 원문" readOnly value={raw} rows={3} />
    <Button loading={copying} onClick={async () => { if (copyLock.current) return; copyLock.current = true; setCopying(true); try { if (new URLSearchParams(location.search).get('tokenCopy') === 'error') throw new Error(); await navigator.clipboard.writeText(raw); setCopyState('복사했습니다.'); } catch { setCopyState('복사에 실패했습니다. 원문을 직접 선택해 복사해 주세요.'); } finally { copyLock.current = false; setCopying(false); } }}>원문 복사</Button>
    <p role="status">{copyState}</p><Checkbox checked={confirmed} onChange={e => setConfirmed(e.target.checked)}>원문을 안전하게 보관했고 다시 조회할 수 없음을 확인했습니다.</Checkbox>
  </Modal>;
}

export function ServiceTokenPreview({ businessId }: { businessId: string }) {
  const [rows, setRows] = useState<ServiceToken[]>([]);
  const [loadError, setLoadError] = useState('');
  const [issued, setIssued] = useState<ServiceToken>();
  const [revoking, setRevoking] = useState<ServiceToken>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const lock = useRef(false);
  const mounted = useRef(true);
  const [form] = Form.useForm();
  const [revokeForm] = Form.useForm();
  const { scenario, retry } = usePreviewLoadState('tokenState');
  function reload() { try { setRows(readTokens(sessionStorage)); setLoadError(''); } catch { setLoadError('저장된 목록을 읽지 못했습니다.'); } }
  useEffect(() => { mounted.current = true; reload(); return () => { mounted.current = false; }; }, []);
  async function mutate(action: () => void) {
    if (lock.current || issued) return;
    lock.current = true; setBusy(true); setError(''); setNotice('');
    try { await new Promise(resolve => setTimeout(resolve, 350)); if (!mounted.current) return; action(); reload(); }
    catch (cause) { if (mounted.current) setError(cause instanceof Error ? cause.message : '변경에 실패했습니다.'); }
    finally { lock.current = false; if (mounted.current) setBusy(false); }
  }
  const visible = scenario === 'empty' ? [] : rows.filter(row => row.businessIds.includes(businessId));
  return <div className="service-token-preview">
    <Alert type="info" showIcon title="개발용 목업 · 실제 발급·인증·API 호출은 수행하지 않습니다. 조직/영역 Scope와 폐기 사유는 서버 계약에 없는 목업 메타데이터입니다." />
    {error && <Alert type="error" title={error} showIcon />}{notice && <Alert type="success" title={notice} />}
    <div className="service-token-columns"><div><Card title="서비스 토큰 목록" extra={`활성 ${visible.filter(r => r.status === 'ACTIVE').length} · 폐기 ${visible.filter(r => r.status === 'REVOKED').length}`}>
      {loadError || scenario === 'loading' || scenario === 'error' ? <FeedbackState state={scenario === 'loading' ? 'loading' : 'error'} title={scenario === 'loading' ? undefined : loadError || '토큰 목록을 불러오지 못했습니다.'} onRetry={() => { reload(); retry(); }} /> : !visible.length ? <FeedbackState state="empty" title="현재 사업에 발급된 토큰이 없습니다." /> : <Table<ServiceToken> rowKey="id" dataSource={visible} scroll={{ x: 800 }} pagination={{ pageSize: 5, showSizeChanger: false }} columns={[
        { title: '토큰명 / 식별', render: (_, row) => <><strong>{row.name}</strong><div>{maskedToken(row)}</div></> },
        { title: 'Scope', render: (_, row) => scopeLabel(row) }, { title: '권한', dataIndex: 'scope' },
        { title: '상태', render: (_, row) => <StatusTag tone={row.status === 'ACTIVE' ? 'success' : 'info'}>{row.status === 'ACTIVE' ? '활성' : '폐기'}</StatusTag> },
        { title: '발급 / 마지막 사용', render: (_, row) => <>{dateLabel(row.createdAt)}<div className="ds-muted">{dateLabel(row.lastUsedAt)}</div></> },
        { title: '관리', render: (_, row) => <Button danger disabled={busy || !!issued || row.status === 'REVOKED'} onClick={() => { revokeForm.resetFields(); setError(''); setRevoking(row); }}>폐기</Button> },
      ]} />}
      <p className="ds-muted">목록에는 원문·해시를 저장하거나 표시하지 않습니다. 메타데이터만 현재 브라우저 세션에 저장합니다.</p>
    </Card><Card title="보안 안내 · 서버에서 적용해야 할 계약"><Table size="small" pagination={false} rowKey="condition" dataSource={[{ condition: '유효한 READ + 허용 사업', result: '허용 범위 요약 조회' }, { condition: '폐기 / 유효하지 않은 토큰', result: '401 거절' }, { condition: '허용하지 않은 사업 / 쓰기 요청', result: '접근 거절' }]} columns={[{ title: '호출 조건', dataIndex: 'condition' }, { title: '서버 동작 안내', dataIndex: 'result' }]} /><p>위 표는 계약 안내이며 실제 인증 테스트 결과가 아닙니다.</p></Card></div>
    <Card title="서비스 토큰 발급"><Form form={form} layout="vertical" initialValues={{ businessIds: [businessId], organization: '전체 조직', area: '전체 영역' }} disabled={busy || !!issued || !!revoking} onFinish={values => void mutate(() => { const row = issueToken(sessionStorage, values, new URLSearchParams(location.search).get('tokenSave') === 'error'); setIssued(row); form.resetFields(); })}>
      <Form.Item name="name" label="토큰명" rules={[{ required: true, whitespace: true, message: '토큰명을 입력해 주세요.' }, { max: 80 }]}><Input maxLength={80} /></Form.Item>
      <Form.Item name="businessIds" label="허용 사업 Scope" rules={[{ required: true, message: '사업을 하나 이상 선택해 주세요.' }]}><Select mode="multiple" options={businesses} /></Form.Item>
      <Form.Item name="organization" label="조직 Scope (목업)"><Select options={['전체 조직', '조직 단위 1', '조직 단위 2'].map(value => ({ value, label: value }))} /></Form.Item>
      <Form.Item name="area" label="영역 Scope (목업)"><Select options={['전체 영역', '영역 1', '영역 2'].map(value => ({ value, label: value }))} /></Form.Item>
      <p>권한: READ · 읽기 전용</p><Button type="primary" htmlType="submit" loading={busy}>서비스 토큰 발급</Button>
    </Form><p className="ds-muted">폐기 전 연동 담당자와 호출 중단 영향을 확인하세요. 폐기한 토큰은 다시 활성화할 수 없습니다.</p></Card></div>
    {issued && <IssuedTokenModal row={issued} onClose={() => setIssued(undefined)} />}
    <Modal title="서비스 토큰 폐기" open={!!revoking} footer={null} closable={!busy} keyboard={!busy} mask={{ closable: !busy }} onCancel={() => { if (!lock.current) setRevoking(undefined); }}>
      {revoking && <><p>{revoking.name} · {maskedToken(revoking)}</p><p>{scopeLabel(revoking)} · READ</p><p>{revoking.createdBy} · {dateLabel(revoking.createdAt)}</p><Alert type="warning" showIcon title="원문은 표시하지 않습니다. 이 토큰을 사용하는 연동은 중단됩니다. 다른 활성 토큰과 업무 데이터는 영향을 받지 않습니다." /></>}
      <Table size="small" rowKey="target" pagination={false} dataSource={[
        { target: '선택한 토큰의 연동', impact: '이 토큰을 사용하는 호출 중단' },
        { target: '다른 활성 토큰', impact: '변경 없음' },
        { target: '과정·할 일·처리 기록', impact: '삭제·변경 없음' },
      ]} columns={[{ title: '영향 대상', dataIndex: 'target' }, { title: '폐기 후 영향', dataIndex: 'impact' }]} />
      {error && <Alert type="error" title={error} />}<Form form={revokeForm} layout="vertical" disabled={busy} onFinish={values => void mutate(() => { const result = revokeToken(sessionStorage, revoking!.id, values.reason, values.confirmed, new URLSearchParams(location.search).get('tokenRevoke') === 'error'); setNotice(result === 'already-revoked' ? '이미 폐기된 토큰입니다. 목록을 갱신했습니다.' : '선택한 토큰을 폐기했습니다.'); setRevoking(undefined); })}>
        <Form.Item name="reason" label="폐기 사유 (목업)" rules={[{ required: true, whitespace: true, message: '폐기 사유를 입력해 주세요.' }]}><Input.TextArea maxLength={500} /></Form.Item>
        <Form.Item name="confirmed" valuePropName="checked" rules={[{ validator: (_, value) => value ? Promise.resolve() : Promise.reject(new Error('중단 영향을 확인해 주세요.')) }]}><Checkbox>연동 담당자와 호출 중단 영향을 확인했습니다.</Checkbox></Form.Item>
        <div className="ds-row"><Button disabled={busy} onClick={() => setRevoking(undefined)}>취소</Button><Button danger type="primary" htmlType="submit" loading={busy}>토큰 폐기</Button></div>
      </Form>
    </Modal>
  </div>;
}


