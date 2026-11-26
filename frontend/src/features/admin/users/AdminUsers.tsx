import { useEffect, useState } from 'react';
import { Alert, Button, Form, Input, Modal, Pagination, Radio, Select } from 'antd';
import bell from '../../leader/assets/member-bell.svg';
import search from '../../leader/assets/member-search.svg';
import history from '../../leader/assets/history.svg';
import back from '../../leader/assets/back.svg';
import { LeaderAvatar } from '../../leader/leaderView.tsx';
import { FeedbackState, StatusTag, useMediaQuery } from '../../../shared/design-system/index.ts';
import { request } from '../../../shared/api/http.ts';
import { type Lookup, lookupApi } from '../../../shared/api/lookupApi.ts';
import { type Page } from '../../../shared/api/page.ts';
import { type UserDto, userApi } from '../../users/userApi.ts';

const labels = { ASSIGNEE: '담당자', LEADER: '리더', ADMIN: '관리자', VIEWER: '열람 전용' };
type Fields = { orgUnitId: string; areaIds: string[]; role: 'ASSIGNEE' | 'LEADER' };
const pageSize = 6;
const panel =
  'rounded-xl border border-(--ds-border) bg-(--ds-workspaceSurface) shadow-[0_5px_16px_rgb(124_136_156/0.05)]';
const iconButton = 'grid size-6 place-items-center border-0 bg-transparent p-0';
const reviewModalStyles = { container: 'rounded-xl! border border-(--ds-border) p-[23px]!', header: 'mb-0!' };
const controls =
  '[&_.ant-btn]:rounded-md! [&_.ant-btn]:shadow-none! [&_.ant-btn-default:not(:disabled)]:bg-(--ds-workspaceSurface)! [&_.ant-input-affix-wrapper]:rounded-md! [&_.ant-input-affix-wrapper]:bg-(--ds-workspaceSurface)! [&_.ant-input]:rounded-md! [&_.ant-select]:rounded-md! [&_.ant-select:not(.ant-select-disabled)]:bg-(--ds-workspaceSurface)!';
const roleTones = { ASSIGNEE: 'progress', LEADER: 'info', ADMIN: 'success', VIEWER: 'neutral' } as const;
type DirectoryUser = UserDto & { applicationVersion?: number; requestedRole?: keyof typeof labels; appliedAt?: string };

function RoleBadge({ role }: { role: keyof typeof labels }) {
  return <StatusTag tone={roleTones[role]}>{labels[role]}</StatusTag>;
}

function MemberSummary({ title, user, detail }: { title: string; user: UserDto; detail: string }) {
  return (
    <div className="grid gap-4 rounded-xl bg-(--ds-brandTintOnSurface) p-4">
      <strong className="text-base">{title}</strong>
      <div className="flex items-start gap-1">
        <LeaderAvatar />
        <div className="grid min-w-0 gap-2">
          <strong>{user.name}</strong>
          <span className="text-xs [overflow-wrap:anywhere]">{detail}</span>
        </div>
      </div>
    </div>
  );
}

export function AdminUsers({
  businessId,
  businessName,
  approvals,
  onNavigate,
}: {
  businessId: string;
  businessName: string;
  approvals: boolean;
  onNavigate: (menu: string) => void;
}) {
  const [query, setQuery] = useState('');
  const [roleFilter, setRoleFilter] = useState<keyof typeof labels>();
  const [pendingCount, setPendingCount] = useState<number>();
  const [org, setOrg] = useState<string>();
  const [page, setPage] = useState(1);
  const [result, setResult] = useState<Page<DirectoryUser>>();
  const [lookups, setLookups] = useState<{ orgs: Lookup[]; areas: Lookup[] }>();
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [selected, setSelected] = useState<DirectoryUser>();
  const [rejection, setRejection] = useState<DirectoryUser>();
  const [reason, setReason] = useState('');
  const [approved, setApproved] = useState<{ user: UserDto; role: Fields['role'] }>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const retry = () => reload((value) => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError(false);
    setResult(undefined);
    Promise.all([
      userApi.users(
        { status: approvals ? 'PENDING' : 'ACTIVE', q: query, orgUnitId: org, page, size: pageSize },
        controller.signal,
      ),
      lookupApi.list('org-units', businessId, controller.signal),
      lookupApi.list('areas', businessId, controller.signal),
    ])
      .then(([users, orgs, areas]) => {
        if (controller.signal.aborted) return;
        if (page > 1 && !users.items.length && users.totalPages < page) {
          setPage(Math.max(1, users.totalPages));
          return;
        }
        setResult(users);
        setLookups({ orgs: orgs.items, areas: areas.items });
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true);
      });
    return () => controller.abort();
  }, [approvals, businessId, query, org, page, revision]);

  useEffect(() => {
    const controller = new AbortController();
    void userApi
      .users({ status: 'PENDING', page: 1, size: 1 }, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setPendingCount(data.totalElements);
      })
      .catch(() => {});
    return () => controller.abort();
  }, [businessId, revision]);

  async function save(fields: Fields) {
    if (!selected || busy) return;
    setBusy(true);
    setError('');
    try {
      if (approvals) {
        await userApi.approve(selected.id, {
          orgUnitId: fields.orgUnitId,
          areaIds: fields.areaIds,
          roles: [{ role: fields.role, scopeType: 'ORG_UNIT', scopeId: fields.orgUnitId }],
          version: selected.version,
        });
      } else {
        await request('/admin/users/' + encodeURIComponent(selected.id), {
          method: 'PATCH',
          body: { areaIds: fields.areaIds, version: selected.version },
        });
      }
      setSelected(undefined);
      if (approvals) setApproved({ user: selected, role: fields.role });
      else setNotice('접근 영역을 저장했습니다.');
      retry();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '저장에 실패했습니다.');
      retry();
    } finally {
      setBusy(false);
    }
  }

  async function reject() {
    if (!rejection || rejection.applicationVersion === undefined || !reason.trim() || busy) return;
    setBusy(true);
    setError('');
    try {
      await userApi.reject(rejection.id, reason, rejection.applicationVersion);
      setRejection(undefined);
      setNotice('가입 신청을 거절했습니다.');
      retry();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '거절 사유를 저장하지 못했습니다.');
    } finally {
      setBusy(false);
    }
  }

  const options = (items?: Lookup[]) =>
    items?.filter((item) => item.active).map((item) => ({ value: item.id, label: item.name })) ?? [];
  const areaName = (id: string) => lookups?.areas.find((item) => item.id === id)?.name ?? id;

  const orgName = (row: UserDto) => lookups?.orgs.find((item) => item.id === row.orgUnitId)?.name ?? '—';
  const scope = (row: UserDto, role?: keyof typeof labels) =>
    [orgName(row), row.areaIds.map(areaName).join(' · ') || '—', role ? labels[role] : '—'].join(' / ');
  const selectUser = (row: DirectoryUser) => {
    setSelected(row);
    setError('');
    setNotice('');
  };
  const closeApproval = () => {
    if (!busy) setSelected(undefined);
  };

  const selectedForm = selected && (
    <Form<Fields>
      key={selected.id}
      layout="vertical"
      className={`[&_.ant-form-item]:mb-3 [&_.ant-form-item-label]:pb-1! [&_.ant-form-item-label_label]:text-xs! [&_.ant-form-item-label_label]:font-bold [&_.ant-input]:h-[42px] [&_.ant-select]:min-h-[42px] ${approvals ? controls : ''}`}
      initialValues={{ orgUnitId: selected.orgUnitId, areaIds: selected.areaIds }}
      onFinish={save}
      disabled={busy}
    >
      {approvals ? (
        <div className="mb-6 grid gap-6 text-[13px]">
          <button
            type="button"
            className={iconButton}
            aria-label="가입 승인 검토 닫기"
            disabled={busy}
            onClick={closeApproval}
          >
            <img src={back} alt="" />
          </button>
          <div aria-hidden="true">
            <StatusTag tone="progress">가입 승인 검토</StatusTag>
          </div>
          <MemberSummary title="신청 내역" user={selected} detail={selected.email} />
        </div>
      ) : (
        <div className="mb-4 grid gap-1 rounded-md bg-(--ds-brandTintOnSurface) p-3">
          <strong>{selected.name}</strong>
          <span className="text-xs text-(--ds-secondary)">{selected.email}</span>
        </div>
      )}
      {error && <Alert className="mb-4" type="error" title={error} showIcon />}
      {approvals ? (
        <>
          <Form.Item label="소속 조직" name="orgUnitId" rules={[{ required: true }]}>
            <Select disabled options={options(lookups?.orgs)} />
          </Form.Item>
          <Form.Item label="부여 역할" name="role" rules={[{ required: true }]}>
            <Radio.Group
              options={[
                { value: 'ASSIGNEE', label: '담당자' },
                { value: 'LEADER', label: '리더 · 조직 단위' },
              ]}
            />
          </Form.Item>
        </>
      ) : (
        <>
          <Form.Item label="사업">
            <Input readOnly value={businessName} />
          </Form.Item>
          <Form.Item label="소속 조직">
            <Input readOnly value={orgName(selected)} />
          </Form.Item>
          <Form.Item label="부여 역할">
            {
              <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
                {Object.entries(labels).map(([role, label]) => {
                  const assigned = selected.roles.some((item) => item.role === role);
                  return (
                    <span
                      key={role}
                      className={`flex min-h-[44px] items-center gap-2 rounded-md border px-2.5 text-xs ${assigned ? 'border-(--ds-brand) bg-(--ds-brandTintOnSurface) font-bold' : 'border-(--ds-border)'}`}
                    >
                      <input
                        aria-label={label}
                        type="checkbox"
                        checked={assigned}
                        disabled
                        className="accent-(--ds-brand)"
                      />
                      {label}
                    </span>
                  );
                })}
              </div>
            }
          </Form.Item>
        </>
      )}
      <Form.Item label="접근 영역" name="areaIds" rules={approvals ? [{ type: 'array', required: true, min: 1 }] : []}>
        <Select disabled={approvals} mode="multiple" options={options(lookups?.areas)} />
      </Form.Item>
      <div className={approvals ? 'mt-6' : 'flex justify-end'}>
        <Button
          type="primary"
          htmlType="submit"
          loading={busy}
          block={approvals}
          className={approvals ? 'h-[38px]! font-bold' : undefined}
        >
          {approvals ? '승인' : '변경사항 저장'}
        </Button>
      </div>
    </Form>
  );

  const rows = result?.items.filter((row) => !roleFilter || row.roles.some((item) => item.role === roleFilter)) ?? [];
  // 옆 패널을 둘 폭(1280px 이상)이 없으면 목록 아래로 밀리지 않게 권한 편집을 팝업으로 연다.
  const sidePanel = useMediaQuery('(min-width: 1280px)');
  const editingOpen = Boolean(selected && !approvals);
  const editing = editingOpen && sidePanel;
  const columns = approvals
    ? ['신청자 / 계정', '소속 조직', '소속 영역', '요청 역할', '신청 일시', '처리']
    : ['사용자 / 계정', '조직', '영역', '역할'];

  return (
    <div className={`mx-auto grid w-full max-w-[1664px] min-w-0 grid-cols-1 gap-6 max-sm:gap-4 ${controls}`}>
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div className="grid gap-2">
          <h1 className="m-0 text-[28px] leading-[42px] font-bold">{approvals ? '가입 승인 대기' : '사용자 권한'}</h1>
          <p className="m-0 text-[13px] text-(--ds-secondary)">
            {approvals ? '신청한 사용자의 소속과 역할을 확인하세요.' : '역할과 조직·영역 접근 범위를 함께 관리합니다.'}
          </p>
        </div>
        <div className="flex flex-wrap gap-3">
          {approvals ? (
            <Button className="h-[38px]" onClick={() => onNavigate('users')}>
              사용자 권한
            </Button>
          ) : (
            <Button
              type="primary"
              className="h-[38px]"
              icon={<img src={bell} alt="" />}
              onClick={() => onNavigate('approvals')}
            >
              가입 승인 대기 {pendingCount ?? '—'}
            </Button>
          )}
          <Button className="h-[38px]" icon={<img src={history} alt="" />} onClick={() => onNavigate('audit')}>
            {approvals ? '처리 이력 보기' : '권한 변경 이력'}
          </Button>
        </div>
      </header>

      {approvals && (
        <div className="mb-2 grid grid-cols-3 gap-4 max-sm:gap-2 max-sm:[&_.ant-card-body]:p-2!">
          {[
            { label: '가입 승인 대기', value: pendingCount, detail: '전체 신청' },
            { label: '오늘 승인', detail: '집계 데이터 없음' },
            { label: '오늘 거절', detail: '집계 데이터 없음' },
          ].map(({ label, value, detail }) => (
            <div className={panel + ' grid gap-2 p-5'} key={label}>
              <span className="text-xs text-(--ds-secondary)">{label}</span>
              <div className="flex items-baseline justify-between gap-2">
                <strong className="text-[32px] leading-[48px]">{value ?? '—'}</strong>
                <span className="text-xs text-(--ds-secondary)">{detail}</span>
              </div>
            </div>
          ))}
        </div>
      )}

      <form
        className="flex flex-wrap gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          setQuery(String(new FormData(event.currentTarget).get('query') ?? '').trim());
          setPage(1);
        }}
      >
        <Input
          name="query"
          aria-label="사용자 검색"
          placeholder={approvals ? '이름 또는 이메일 검색' : '사용자 검색'}
          className={'h-[38px] max-w-full ' + (approvals ? 'w-[370px]!' : 'w-[250px]!')}
          prefix={<img src={search} alt="" />}
          allowClear
          onChange={(event) => {
            if (!event.target.value) {
              setQuery('');
              setPage(1);
            }
          }}
        />
        <button type="submit" className="sr-only focus:not-sr-only">
          검색
        </button>
        {!approvals && (
          <>
            <Select
              aria-label="조직"
              placeholder="전체 조직"
              className="h-[38px] min-w-28"
              value={org}
              options={options(lookups?.orgs)}
              allowClear
              onChange={(value) => {
                setOrg(value);
                setPage(1);
                setSelected(undefined);
              }}
            />
            <Select
              aria-label="역할 필터"
              title="현재 페이지 내 역할 필터"
              className="h-[38px] min-w-26"
              placeholder="역할 전체"
              allowClear
              value={roleFilter}
              onChange={setRoleFilter}
              options={Object.entries(labels).map(([value, label]) => ({ value, label }))}
            />
          </>
        )}
      </form>
      {notice && <Alert type="success" title={notice} showIcon />}

      <div
        className={editing ? 'grid min-w-0 items-start gap-6 xl:grid-cols-[minmax(0,53fr)_minmax(0,46fr)]' : 'min-w-0'}
      >
        <section
          aria-label={approvals ? '가입 승인 대기 목록' : '사용자 목록'}
          className={panel + (approvals ? ' overflow-hidden' : ' grid min-w-0 gap-5 p-6')}
        >
          {!approvals && (
            <div className="flex items-center justify-between gap-3">
              <h2 className="m-0 text-xl font-bold">사용자 목록</h2>
              {result && <span className="text-xs text-(--ds-secondary)">전체 {result.totalElements}명</span>}
            </div>
          )}
          {loadError ? (
            <FeedbackState state="error" onRetry={retry} />
          ) : (
            <>
              <div
                className="overflow-x-auto rounded-xl border border-(--ds-border)"
                tabIndex={0}
                role="region"
                aria-label={approvals ? '가입 승인 대기 표' : '사용자 권한 표'}
              >
                <table
                  className={
                    'w-full table-fixed border-collapse text-[13px] ' +
                    (approvals ? 'min-w-[568px] xl:min-w-[760px]' : 'min-w-[520px]')
                  }
                >
                  {approvals && (
                    <colgroup>
                      <col className="w-[23%]" />
                      {columns.slice(1, -1).map((column) => (
                        <col key={column} />
                      ))}
                      <col className="w-[128px] xl:w-[140px]" />
                    </colgroup>
                  )}
                  <thead className="bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary)">
                    <tr>
                      {columns.map((column, index) => (
                        <th
                          scope="col"
                          key={column}
                          className={
                            'h-[50px] font-semibold ' + (index === 0 ? 'px-3 text-left xl:px-6' : 'px-2 text-center')
                          }
                        >
                          {column}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((row) => (
                      <tr
                        key={row.id}
                        className={`border-t border-(--ds-border) ${editing ? 'h-20' : 'h-[84px]'} ${row.id === selected?.id ? 'bg-(--ds-subtle)' : ''}`}
                      >
                        <td className="px-3 py-3 xl:px-6">
                          <button
                            type="button"
                            aria-expanded={approvals ? undefined : row.id === selected?.id}
                            className="flex max-w-full items-start gap-2 border-0 bg-transparent p-0 text-left text-inherit [font:inherit]"
                            onClick={() => selectUser(row)}
                          >
                            <LeaderAvatar />
                            <span className="grid min-w-0 gap-1.5">
                              <strong>{row.name}</strong>
                              <span
                                className="truncate text-xs text-(--ds-secondary) max-xl:whitespace-normal max-xl:break-all"
                                title={row.email}
                              >
                                {row.email}
                              </span>
                            </span>
                          </button>
                        </td>
                        <td className="px-2 text-center">{orgName(row)}</td>
                        <td className="px-2 text-center">{row.areaIds.map(areaName).join(' · ') || '—'}</td>
                        <td className="px-2 text-center">
                          <div className="flex flex-wrap justify-center gap-1">
                            {approvals ? (
                              row.requestedRole ? (
                                <RoleBadge role={row.requestedRole} />
                              ) : (
                                '—'
                              )
                            ) : (
                              row.roles.map((role) => <RoleBadge key={role.id} role={role.role} />)
                            )}
                          </div>
                        </td>
                        {approvals && (
                          <>
                            <td className="px-2 text-center text-xs text-(--ds-secondary)">
                              {row.appliedAt
                                ? new Intl.DateTimeFormat('ko-KR', {
                                    timeZone: 'Asia/Seoul',
                                    month: '2-digit',
                                    day: '2-digit',
                                    hour: '2-digit',
                                    minute: '2-digit',
                                    hour12: false,
                                  }).format(new Date(row.appliedAt))
                                : '—'}
                            </td>
                            <td className="px-2">
                              <div className="flex justify-center gap-1 [&_.ant-btn]:px-2 xl:gap-2 xl:[&_.ant-btn]:px-3">
                                <Button type="primary" className="h-[38px]" onClick={() => selectUser(row)}>
                                  승인
                                </Button>
                                <Button
                                  danger
                                  className="h-[38px]"
                                  onClick={() => {
                                    setRejection(row);
                                    setReason('');
                                    setError('');
                                    setNotice('');
                                  }}
                                >
                                  거절
                                </Button>
                              </div>
                            </td>
                          </>
                        )}
                      </tr>
                    ))}
                    {!rows.length && (
                      <tr className="h-[84px] border-t border-(--ds-border)">
                        <td colSpan={columns.length} className="text-center text-(--ds-secondary)" role="status">
                          {result ? '조회된 사용자가 없습니다.' : '불러오는 중입니다.'}
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
              <div
                className={
                  'relative flex flex-wrap items-center justify-center gap-2 ' +
                  (approvals ? 'min-h-16 border-t border-(--ds-border) px-6 py-3' : '')
                }
              >
                {approvals && result && (
                  <p className="m-0 text-xs text-(--ds-secondary) lg:absolute lg:left-6">
                    총 {result.totalElements}건 · 승인 전에는 업무 데이터에 접근할 수 없습니다.
                  </p>
                )}
                {result && (
                  <Pagination
                    className="[&_.ant-pagination-item]:min-w-4! [&_.ant-pagination-item]:border-0! [&_.ant-pagination-item]:bg-transparent! [&_.ant-pagination-item]:text-xs [&_.ant-pagination-item-active_a]:text-(--ds-text)!"
                    size="small"
                    current={page}
                    total={result.totalElements}
                    pageSize={pageSize}
                    onChange={setPage}
                    showSizeChanger={false}
                  />
                )}
              </div>
            </>
          )}
        </section>
        {editing && (
          <section aria-labelledby="admin-user-edit" className={panel + ' grid min-w-0 gap-3 p-6'}>
            <button
              type="button"
              className={iconButton}
              aria-label="권한 편집 닫기"
              disabled={busy}
              onClick={() => setSelected(undefined)}
            >
              <img src={back} alt="" />
            </button>
            <h2 id="admin-user-edit" className="m-0 text-xl font-bold">
              권한 편집
            </h2>
            {selectedForm}
          </section>
        )}
      </div>

      <Modal
        title={<span className="sr-only">권한 편집</span>}
        open={editingOpen && !sidePanel}
        destroyOnHidden
        width={520}
        centered
        footer={null}
        closable={false}
        classNames={reviewModalStyles}
        onCancel={() => {
          if (!busy) setSelected(undefined);
        }}
      >
        {!sidePanel && editingOpen && (
          <div className="grid min-w-0 gap-3">
            <button
              type="button"
              className={iconButton}
              aria-label="권한 편집 닫기"
              disabled={busy}
              onClick={() => setSelected(undefined)}
            >
              <img src={back} alt="" />
            </button>
            <h2 className="m-0 text-xl font-bold">권한 편집</h2>
            {selectedForm}
          </div>
        )}
      </Modal>
      <Modal
        title={<span className="sr-only">가입 승인 검토</span>}
        open={approvals && Boolean(selected)}
        destroyOnHidden
        width={483}
        centered
        footer={null}
        closable={false}
        classNames={reviewModalStyles}
        onCancel={closeApproval}
      >
        {approvals && selectedForm}
      </Modal>
      <Modal
        title={<span className="sr-only">거절 검토</span>}
        open={Boolean(rejection)}
        destroyOnHidden
        width={483}
        centered
        footer={null}
        closable={false}
        classNames={reviewModalStyles}
        onCancel={() => {
          if (!busy) setRejection(undefined);
        }}
      >
        {rejection && (
          <form
            className={`grid gap-6 text-[13px] ${controls}`}
            onSubmit={(event) => {
              event.preventDefault();
              void reject();
            }}
          >
            <button
              type="button"
              className={iconButton}
              aria-label="거절 검토 닫기"
              disabled={busy}
              onClick={() => setRejection(undefined)}
            >
              <img src={back} alt="" />
            </button>
            <div aria-hidden="true">
              <StatusTag tone="danger">거절 검토</StatusTag>
            </div>
            <MemberSummary title="거절 내역" user={rejection} detail={scope(rejection, rejection.requestedRole)} />
            <label className="grid gap-2 font-bold">
              거절 사유 *
              <Input
                className="h-[42px] font-normal"
                value={reason}
                onChange={(event) => setReason(event.target.value)}
                maxLength={2000}
                required
                disabled={busy}
              />
            </label>
            <div className="grid gap-4">
              <p className="m-0 text-xs text-(--ds-secondary)">거부 사유는 신청자에게 표시됩니다.</p>
              {rejection.applicationVersion === undefined && (
                <p className="m-0 text-xs text-(--ds-secondary)">
                  신청 버전을 조회할 수 없어 현재 거절 사유를 저장할 수 없습니다.
                </p>
              )}
              {error && <Alert type="error" title={error} showIcon />}
              <Button
                danger
                htmlType="submit"
                className="h-[38px]"
                loading={busy}
                disabled={!reason.trim() || rejection.applicationVersion === undefined}
              >
                사유 저장
              </Button>
            </div>
          </form>
        )}
      </Modal>
      <Modal
        title="승인이 완료되었습니다."
        open={Boolean(approved)}
        destroyOnHidden
        width={483}
        centered
        footer={null}
        closable={false}
        onCancel={() => setApproved(undefined)}
        classNames={{
          container: 'rounded-xl! border border-(--ds-border) p-[23px]!',
          header: 'mb-6!',
          title: 'text-xl! leading-[30px]! font-extrabold!',
        }}
      >
        {approved && (
          <div className={`grid gap-6 text-[13px] ${controls}`}>
            <MemberSummary title="승인 내역" user={approved.user} detail={scope(approved.user, approved.role)} />
            <Button className="h-[38px] font-bold" onClick={() => setApproved(undefined)}>
              확인
            </Button>
          </div>
        )}
      </Modal>
    </div>
  );
}
