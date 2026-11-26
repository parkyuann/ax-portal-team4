import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Checkbox, Form, Input, Modal, Select, Table } from 'antd';
import type { AuthContext } from '../../auth/types.ts';
import { FeedbackState, StatusTag } from '../../../shared/design-system/index.ts';
import { AdminSettingsPanel, settingsTableClass } from './AdminSettingsPanel.tsx';
import copyIcon from './assets/copy.svg';
import infoIcon from './assets/info.svg';
import dangerIcon from './assets/danger.svg';
import keyIcon from './assets/key.svg';
import { ApiError, request } from '../../../shared/api/http.ts';
import { type Page } from '../../../shared/api/page.ts';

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
const dateLabel = (value: string | null) =>
  value ? new Date(value).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' }) : '—';
const tokenModalClass = 'max-h-[calc(100dvh-64px)] overflow-y-auto rounded-xl bg-(--ds-workspaceSurface) p-5! sm:p-8!';
const tokenSummaryClass = 'grid gap-2 rounded-lg bg-(--ds-subtle) p-4 text-sm';
const noticeClass = 'rounded-lg bg-(--ds-brandTintOnSurface) p-4 text-sm';

function IssuedTokenModal({ issued, scope, onClose }: { issued: IssueResponse; scope: string; onClose: () => void }) {
  const [copyStatus, setCopyStatus] = useState('');
  const [confirmed, setConfirmed] = useState(false);
  async function copyToken() {
    try {
      await navigator.clipboard.writeText(issued.token);
      setCopyStatus('복사했습니다.');
    } catch {
      setCopyStatus('복사에 실패했습니다. 원문을 직접 선택해 복사해 주세요.');
    }
  }
  return (
    <Modal
      open
      centered
      width={600}
      title={<span className="text-[22px] font-extrabold">발급된 서비스 토큰 원문</span>}
      onCancel={onClose}
      closable={confirmed}
      keyboard={confirmed}
      mask={{ closable: false }}
      footer={null}
      classNames={{ container: tokenModalClass }}
    >
      <div className="grid gap-6 pt-4">
        <p className="m-0 text-sm text-(--ds-secondary)">
          원문은 이 화면에서 한 번만 표시됩니다. 닫기 전에 안전한 저장소에 보관하세요.
        </p>
        <div>
          <StatusTag tone="danger">원문 1회 공개</StatusTag>
        </div>
        <div className={tokenSummaryClass}>
          <strong className="text-base">{issued.client.name}</strong>
          <span>사업 · {scope}</span>
          <span>읽기 전용</span>
          <span className="text-(--ds-secondary)">발급 · {dateLabel(issued.client.createdAt)}</span>
        </div>
        <div className="grid gap-2">
          <label htmlFor="issued-token" className="font-bold">
            토큰 원문
          </label>
          <Input.TextArea
            id="issued-token"
            className="border-(--ds-brand)! bg-(--ds-brandTintOnSurface)!"
            readOnly
            value={issued.token}
            rows={2}
          />
          <div className="flex items-center justify-end gap-3">
            <span role="status">{copyStatus}</span>
            <Button icon={<img src={copyIcon} alt="" />} onClick={() => void copyToken()}>
              원문 복사
            </Button>
          </div>
        </div>
        <p className={'m-0 flex items-start gap-2 ' + noticeClass}>
          <img src={infoIcon} alt="" />
          토큰 원문은 승인된 보안 저장소에 보관하세요. 메시지나 공유 문서에 원문을 붙여 넣지 마세요.
        </p>
        <Checkbox checked={confirmed} onChange={(event) => setConfirmed(event.target.checked)}>
          원문을 안전하게 복사·보관했음을 확인합니다.
        </Checkbox>
        <div className="flex justify-end">
          <Button type="primary" disabled={!confirmed} onClick={onClose}>
            확인
          </Button>
        </div>
      </div>
    </Modal>
  );
}

function mutationError(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.status === 422) return '토큰명과 허용 사업을 확인해 주세요.';
    if (cause.status === 404) return '토큰을 찾을 수 없습니다. 목록을 다시 확인해 주세요.';
    return cause.message;
  }
  return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.';
}

export function AdminTokenList({
  businessId,
  businesses,
}: {
  businessId: string;
  businesses: AuthContext['availableBusinesses'];
}) {
  const [form] = Form.useForm<IssueValues>();
  const [result, setResult] = useState<Page<ApiClient>>();
  const [listError, setListError] = useState(false);
  const [page, setPage] = useState(1);
  const [revision, reload] = useState(0);
  const [issued, setIssued] = useState<IssueResponse>();
  const [revoking, setRevoking] = useState<ApiClient>();
  const [revokeConfirmed, setRevokeConfirmed] = useState(false);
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
      .then((data) => {
        if (!controller.signal.aborted) setResult(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setListError(true);
      });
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
      if (!controller.signal.aborted) reload((value) => value + 1);
    } catch (cause) {
      if (!controller.signal.aborted) setError(mutationError(cause));
    } finally {
      mutation.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  function issue({ name, businessIds }: IssueValues) {
    return mutate(async (signal) => {
      const issued = await request<IssueResponse>(apiClientsPath, {
        method: 'POST',
        body: { name: name.trim(), scope: 'READ', businessIds },
        signal,
      });
      if (signal.aborted) return;
      setIssued(issued);
      setPage(1);
      form.resetFields();
    });
  }

  function revoke(row: ApiClient) {
    return mutate(async (signal) => {
      await request(`${apiClientsPath}/${encodeURIComponent(row.id)}`, { method: 'DELETE', signal });
      if (signal.aborted) return;
      setRevoking(undefined);
      setNotice('선택한 토큰을 폐기했습니다.');
    });
  }

  const names = new Map(businesses.map((business) => [business.id, business.name]));
  const scopeLabel = (row: ApiClient) => row.businessIds.map((id) => names.get(id) ?? id).join(', ');
  return (
    <div className="grid min-w-0 grid-cols-1 items-start gap-6 xl:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)]">
      <div className="grid min-w-0 gap-5">
        <AdminSettingsPanel title="서비스 토큰 목록">
          {notice && <Alert type="success" showIcon title={notice} />}
          {listError ? (
            <FeedbackState
              state="error"
              title="토큰 목록을 불러오지 못했습니다."
              onRetry={() => reload((value) => value + 1)}
            />
          ) : (
            <Table<ApiClient>
              className={settingsTableClass}
              rowKey="id"
              loading={!result}
              dataSource={result?.items}
              pagination={{
                current: page,
                pageSize,
                total: result?.totalElements,
                showSizeChanger: false,
                onChange: setPage,
              }}
              tableLayout="fixed"
              scroll={{ x: 520 }}
              columns={[
                {
                  title: '토큰명 / 발급',
                  width: '32%',
                  render: (_, row) => (
                    <>
                      <strong className="wrap-anywhere">{row.name}</strong>
                      <div className="text-xs text-(--ds-secondary)">{dateLabel(row.createdAt)}</div>
                    </>
                  ),
                },
                { title: 'Scope', width: '18%', render: (_, row) => scopeLabel(row) },
                { title: '권한', width: '15%', render: () => <span className="whitespace-nowrap">읽기 전용</span> },
                {
                  title: '상태',
                  width: '13%',
                  render: (_, row) => (
                    <StatusTag tone={row.revokedAt ? 'info' : 'success'}>{row.revokedAt ? '폐기' : '활성'}</StatusTag>
                  ),
                },
                {
                  title: '관리',
                  width: '22%',
                  render: (_, row) =>
                    row.revokedAt ? (
                      <span className="text-xs text-(--ds-secondary)">{dateLabel(row.revokedAt)}</span>
                    ) : (
                      <Button
                        danger
                        size="small"
                        disabled={busy}
                        onClick={() => {
                          setError('');
                          setRevokeConfirmed(false);
                          setRevoking(row);
                        }}
                      >
                        폐기하기
                      </Button>
                    ),
                },
              ]}
            />
          )}
        </AdminSettingsPanel>
        <AdminSettingsPanel title="보안 안내 · 서버 검증 동작">
          <div className="overflow-hidden rounded-lg border border-(--ds-border)">
            <table className="w-full border-collapse text-left text-sm">
              <thead className="bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary)">
                <tr>
                  <th className="p-4">호출 조건</th>
                  <th className="p-4">서버 동작</th>
                </tr>
              </thead>
              <tbody className="[&_td]:border-t [&_td]:border-(--ds-border) [&_td]:p-4">
                <tr>
                  <td>폐기된 토큰으로 API 호출</td>
                  <td className="font-semibold text-(--ds-danger)">401 Unauthorized</td>
                </tr>
                <tr>
                  <td>연동 API에서 허용 사업 조회</td>
                  <td className="font-semibold text-(--ds-success)">정상 응답</td>
                </tr>
                <tr>
                  <td>허용 사업 범위 밖의 조회</td>
                  <td className="font-semibold text-(--ds-danger)">403 Forbidden</td>
                </tr>
              </tbody>
            </table>
          </div>
        </AdminSettingsPanel>
      </div>
      <AdminSettingsPanel title="서비스 토큰 발급">
        {error && !revoking && <Alert type="error" showIcon title={error} />}
        <Form
          form={form}
          layout="vertical"
          initialValues={{ businessIds: names.has(businessId) ? [businessId] : [] }}
          disabled={busy || Boolean(issued || revoking)}
          onFinish={(values) => void issue(values)}
        >
          <Form.Item
            name="name"
            label="토큰명"
            rules={[
              { required: true, whitespace: true, message: '토큰명을 입력해 주세요.' },
              { max: 200, message: '토큰명은 200자 이하여야 합니다.' },
            ]}
          >
            <Input maxLength={200} />
          </Form.Item>
          <Form.Item
            name="businessIds"
            label="허용 사업"
            rules={[{ required: true, type: 'array', min: 1, message: '사업을 하나 이상 선택해 주세요.' }]}
          >
            <Select mode="multiple" options={businesses.map(({ id, name }) => ({ value: id, label: name }))} />
          </Form.Item>
          <p className="font-semibold">읽기 전용 · 허용 사업 단위</p>
          <p className={'flex items-start gap-2 ' + noticeClass}>
            <img src={infoIcon} alt="" />
            발급 완료 시 원문을 한 번만 표시합니다. 안전한 보관 위치를 준비해 주세요.
          </p>
          <div className="mt-5 flex justify-end">
            <Button type="primary" htmlType="submit" icon={<img src={keyIcon} alt="" />} loading={busy && !revoking}>
              토큰 발급
            </Button>
          </div>
        </Form>
      </AdminSettingsPanel>
      {issued && (
        <IssuedTokenModal issued={issued} scope={scopeLabel(issued.client)} onClose={() => setIssued(undefined)} />
      )}
      {revoking && (
        <Modal
          open
          centered
          width={600}
          title={<span className="text-[22px] font-extrabold">서비스 토큰을 폐기할까요?</span>}
          okText="토큰 폐기"
          cancelText="취소"
          classNames={{ container: tokenModalClass, footer: 'pt-4' }}
          okButtonProps={{ danger: true, disabled: !revokeConfirmed }}
          confirmLoading={busy}
          closable={!busy}
          keyboard={!busy}
          mask={{ closable: false }}
          onCancel={() => {
            if (!mutation.current) {
              setRevoking(undefined);
              setError('');
            }
          }}
          onOk={() => void revoke(revoking)}
        >
          <div className="grid gap-6 pt-4">
            <p className="m-0 text-sm text-(--ds-secondary)">
              이 토큰을 사용하는 외부 연동의 영향을 확인한 후 폐기하세요.
            </p>
            <div>
              <StatusTag tone="danger">활성 토큰 · 폐기 전</StatusTag>
            </div>
            <div className={tokenSummaryClass}>
              <strong className="text-base">{revoking.name}</strong>
              <span>Scope · {scopeLabel(revoking)}</span>
              <span>읽기 전용 · 발급 {dateLabel(revoking.createdAt)}</span>
              <span className="text-(--ds-secondary)">최근 사용 · {dateLabel(revoking.lastUsedAt)}</span>
            </div>
            <div className="overflow-hidden rounded-lg border border-(--ds-border) text-sm">
              <div className="grid grid-cols-[2fr_1fr] gap-3 bg-(--ds-brandTintOnSurface) p-4 font-semibold text-(--ds-secondary)">
                <span>확인할 영향</span>
                <span>폐기 후</span>
              </div>
              <div className="grid grid-cols-[2fr_1fr] gap-3 border-t border-(--ds-border) p-4">
                <span>이 토큰을 사용하는 외부 연동</span>
                <span>조회 요청 차단</span>
              </div>
              <div className="grid grid-cols-[2fr_1fr] gap-3 border-t border-(--ds-border) p-4">
                <span>이 토큰을 사용하는 API 호출</span>
                <strong className="text-(--ds-danger)">401 Unauthorized</strong>
              </div>
            </div>
            <p className="m-0 flex items-start gap-2 rounded-lg bg-(--ds-dangerBg) p-4 text-sm">
              <img src={dangerIcon} alt="" />
              폐기 후 이 토큰으로는 더 이상 접근할 수 없습니다.
            </p>
            <Checkbox
              checked={revokeConfirmed}
              disabled={busy}
              onChange={(event) => setRevokeConfirmed(event.target.checked)}
            >
              연동 서비스의 중단 영향을 확인했습니다.
            </Checkbox>
            {error && <Alert type="error" showIcon title={error} />}
          </div>
        </Modal>
      )}
    </div>
  );
}
