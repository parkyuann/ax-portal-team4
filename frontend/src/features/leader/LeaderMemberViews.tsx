import type { ReactNode } from 'react';
import { LeaderIcon } from './LeaderIcon.tsx';
import { useContext, useRef, useState, useEffect } from 'react';
import { Alert, Input, Modal, Pagination } from 'antd';
import type { LeaderDataSource } from './leaderData.ts';
import { FeedbackState, useDesignSystem, useMediaQuery } from '../../shared/design-system/index.ts';
import { LabelContext, LeaderAvatar, LeaderBadge, useLabels } from './leaderView.tsx';
import { leaderUi as ui } from './leaderUi.ts';
import historyIcon from './assets/history.svg';
import infoIcon from './assets/member-info.svg';
import { ApiError } from '../../shared/api/http.ts';
import { type UserDto } from '../users/userApi.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

const roleNames = { ASSIGNEE: '담당자', LEADER: '리더', VIEWER: '열람 전용', ADMIN: '관리자' };

export function MemberDirectoryHeader({ pending, children }: { pending: boolean; children: ReactNode }) {
  return (
    <header className="flex flex-wrap items-center justify-between gap-4">
      <div className="grid gap-1.5">
        <h1 className="m-0 text-[28px] font-bold leading-[42px]">{pending ? '가입 승인 대기' : '사용자 권한'}</h1>
        <p className="text-[13px] text-(--ds-secondary)">
          {pending ? '신청한 사용자의 소속과 역할을 확인하세요.' : '역할과 조직·영역 접근 범위를 함께 관리합니다.'}
        </p>
      </div>
      <div className="flex flex-wrap gap-3">{children}</div>
    </header>
  );
}

export function MemberApprovalSummary({
  count,
  approved,
  rejected,
}: {
  count?: number;
  approved?: number;
  rejected?: number;
}) {
  return (
    <div className="grid grid-cols-3 gap-4 max-[600px]:grid-cols-1">
      {[
        { label: '가입 승인 대기', value: count, description: '전체 신청' },
        { label: '오늘 승인', value: approved, description: '처리 결과' },
        { label: '오늘 거절', value: rejected, description: '사유 기록' },
      ].map(({ label, value, description }) => (
        <section
          key={label}
          className="grid gap-2 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-5 shadow-(--ds-shadow)"
        >
          <p className="text-[13px] text-(--ds-secondary)">{label}</p>
          <div className="flex items-baseline justify-between">
            <strong className="text-[32px] leading-[42px]">{value ?? '—'}</strong>
            <span className="text-xs text-(--ds-secondary)">{description}</span>
          </div>
        </section>
      ))}
    </div>
  );
}

export function LeaderMembers({
  source,
  pending,
  onNavigate,
}: {
  source: LeaderDataSource;
  pending: boolean;
  onNavigate: (view: string) => void;
}) {
  const { getContainer } = useDesignSystem();
  const lookup = useContext(LabelContext);
  const labels = useLabels();
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [orgUnitId, setOrg] = useState<string>();
  const [role, setRole] = useState('');
  const [page, setPage] = useState(1);
  const [selected, select] = useState<UserDto>();
  const [action, setAction] = useState<'detail' | 'approve' | 'reject'>('detail');
  const [notice, setNotice] = useState('');
  const [historyOpen, showHistory] = useState(false);
  const [history, setHistory] = useState<{ name: string; action: string; at: string }[]>([]);
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(query);
      setPage(1);
      select(undefined);
    }, 250);
    return () => clearTimeout(timer);
  }, [query]);
  const result = useAsyncLoad(
    (signal) => source.users(pending, search, page, signal, { orgUnitId }),
    [source, pending, search, page, orgUnitId],
  );
  const approvals = useAsyncLoad((signal) => source.users(true, '', 1, signal), [source, notice]);
  const filtered = (result.data?.items ?? []).filter((user) => !role || user.roles.some((item) => item.role === role));
  const detailOpen = Boolean(selected && action === 'detail');
  // 옆 패널을 둘 폭이 없으면 목록 아래로 밀리지 않게 권한 정보를 팝업으로 연다.
  const sidePanel = useMediaQuery('(min-width: 1150px)');
  const expanded = detailOpen && sidePanel;
  const selectedPanel = selected && (
    <MemberPanel key={selected.id} source={source} userId={selected.id} onClose={() => select(undefined)} />
  );
  function changed(label: string) {
    if (selected)
      setHistory((items) => [{ name: selected.name, action: label, at: new Date().toISOString() }, ...items]);
    select(undefined);
    setNotice(label);
    result.retry();
    approvals.retry();
  }
  return (
    <div
      className={`leader-members-page grid min-w-0 grid-cols-1 gap-6 py-12 ${expanded ? 'px-[100px]' : 'px-[200px]'} max-[1500px]:px-12 max-[1100px]:px-8 max-[1100px]:py-8 max-sm:px-5 max-sm:py-5`}
    >
      <MemberDirectoryHeader pending={pending}>
        {!pending && (
          <button className={ui.primary} onClick={() => onNavigate('leader-approvals')}>
            <LeaderIcon name="memberBell" />
            가입 승인 대기 {approvals.data?.totalElements ?? '—'}
          </button>
        )}
        <button className={ui.button} onClick={() => showHistory(true)}>
          <img src={historyIcon} alt="" />
          {pending ? '처리 이력 보기' : '권한 변경 이력'}
        </button>
      </MemberDirectoryHeader>
      {pending && (
        <MemberApprovalSummary
          count={approvals.data?.totalElements}
          approved={source.presentation?.approvalStats?.approvedToday}
          rejected={source.presentation?.approvalStats?.rejectedToday}
        />
      )}
      <p className="flex items-center gap-2.5 rounded-md bg-(--ds-brandTintOnSurface) p-3.5 text-[13px]">
        <img src={infoIcon} alt="" />
        <span>
          {pending
            ? '리더는 허용된 조직·영역의 신청만 승인할 수 있습니다.'
            : '리더는 허용된 조직·영역의 신청을 승인할 수 있습니다. 기존 사용자 권한 변경은 관리자에게 요청합니다.'}
        </span>
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <label
          className={`${ui.control} ${expanded ? '[[data-theme=dark]_&]:bg-(--ds-subtle)' : ''} flex ${pending ? 'w-[369px]' : 'w-[250px]'} max-w-full items-center gap-2`}
        >
          <LeaderIcon name="memberSearch" />
          <input
            className="w-full min-w-0 border-0 bg-transparent p-0 text-[13px] text-(--ds-text) outline-none"
            aria-label="사용자 검색"
            placeholder={pending ? '이름 또는 이메일 검색' : '사용자 검색'}
            value={query}
            maxLength={200}
            onChange={(event) => setQuery(event.target.value)}
          />
        </label>
        {!pending && (
          <>
            <select
              className={ui.control}
              aria-label="조직 필터"
              value={orgUnitId ?? ''}
              onChange={(event) => {
                setOrg(event.target.value || undefined);
                setPage(1);
                select(undefined);
              }}
            >
              <option value="">전체 조직</option>
              {lookup.organizations.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name}
                </option>
              ))}
            </select>
            <select
              className={ui.control}
              aria-label="역할 필터"
              title="현재 페이지 내 역할 필터"
              value={role}
              onChange={(event) => setRole(event.target.value)}
            >
              <option value="">역할 전체</option>
              {Object.entries(roleNames).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </>
        )}
        {pending && (
          <button className={`${ui.button} ml-auto`} onClick={result.retry}>
            최신순 ↓
          </button>
        )}
        {(query || orgUnitId || role) && (
          <button
            className={ui.link}
            onClick={() => {
              setQuery('');
              setOrg(undefined);
              setRole('');
              setPage(1);
            }}
          >
            초기화
          </button>
        )}
      </div>
      {notice && <Alert type="success" title={notice} closable onClose={() => setNotice('')} />}
      <div
        className={`grid items-start gap-5 ${expanded ? 'min-[1150px]:grid-cols-[minmax(0,1000fr)_minmax(0,603fr)]' : ''}`}
      >
        <section
          className={`${ui.card} ${pending ? 'min-h-[510px] !p-0 overflow-hidden' : 'border border-solid border-(--ds-border)'}`}
          aria-label="사용자 목록"
        >
          {!pending && (
            <div className="mb-5 flex items-center justify-between">
              <h2>사용자 목록</h2>
              <span className="text-xs text-(--ds-secondary)">전체 {result.data?.totalElements ?? '—'}명</span>
            </div>
          )}
          <AsyncLoadState {...result} />
          {result.data &&
            (filtered.length ? (
              <div
                className={`overflow-x-auto ${pending ? '' : 'rounded-xl border border-solid border-(--ds-border)'}`}
              >
                <table className={`${ui.table} ${pending ? 'min-w-[950px]' : ''}`}>
                  <colgroup>
                    {pending ? (
                      <>
                        <col className="w-[27%]" />
                        <col className="w-[15%]" />
                        <col className="w-[14%]" />
                        <col className="w-[13%]" />
                        <col className="w-[17%]" />
                        <col className="w-[14%]" />
                      </>
                    ) : (
                      <>
                        <col className="w-[36%]" />
                        <col className="w-[23%]" />
                        <col className="w-[25%]" />
                        <col className="w-[16%]" />
                      </>
                    )}
                  </colgroup>
                  <thead>
                    <tr>
                      <th>{pending ? '신청자 / 계정' : '사용자 / 계정'}</th>
                      <th>{pending ? '소속 조직' : '조직'}</th>
                      <th>{pending ? '소속 영역' : '영역'}</th>
                      <th>{pending ? '요청 역할' : '역할'}</th>
                      {pending && (
                        <>
                          <th>신청 일시</th>
                          <th>처리</th>
                        </>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {filtered.map((user) => (
                      <tr key={user.id} className={`h-[84px] ${selected?.id === user.id ? 'bg-(--ds-subtle)' : ''}`}>
                        <td>
                          <button
                            className="flex w-full items-start gap-2 border-0 bg-transparent p-0 text-left text-(--ds-text)"
                            onClick={() => {
                              select(user);
                              setAction('detail');
                            }}
                          >
                            <LeaderAvatar />
                            <span className="grid gap-1">
                              <strong className="text-sm">{user.name}</strong>
                              <span className="break-all text-xs text-(--ds-secondary)">{user.email}</span>
                            </span>
                          </button>
                        </td>
                        <td>{labels.org(user.orgUnitId)}</td>
                        <td>{user.areaIds.map(labels.area).join(' · ') || '영역 미배정'}</td>
                        <td>
                          {user.roles.length ? (
                            user.roles.map((item) => (
                              <LeaderBadge key={item.id} neutral={item.role === 'VIEWER'}>
                                {roleNames[item.role]}
                              </LeaderBadge>
                            ))
                          ) : (
                            <LeaderBadge>담당자</LeaderBadge>
                          )}
                        </td>
                        {pending && (
                          <>
                            <td className="text-(--ds-muted)">
                              {source.presentation?.applicationDates?.[user.id] ?? '—'}
                            </td>
                            <td>
                              <div className="flex gap-2">
                                <button
                                  className={ui.primary}
                                  onClick={() => {
                                    select(user);
                                    setAction('approve');
                                  }}
                                >
                                  승인
                                </button>
                                <button
                                  className={ui.reject}
                                  onClick={() => {
                                    select(user);
                                    setAction('reject');
                                  }}
                                >
                                  거절
                                </button>
                              </div>
                            </td>
                          </>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <FeedbackState
                state="empty"
                title={pending ? '대기 중인 신청이 없습니다.' : '조건에 맞는 구성원이 없습니다.'}
              />
            ))}
          {result.data && (
            <div className={`${pending ? 'mt-[84px] px-6 pb-5' : 'mt-5'} flex min-h-6 items-center justify-center`}>
              <Pagination
                className={ui.pagination}
                current={page}
                pageSize={6}
                total={result.data.totalElements}
                showSizeChanger={false}
                onChange={(value) => {
                  setPage(value);
                  select(undefined);
                }}
              />
            </div>
          )}
        </section>
        {expanded && (
          <section className={`${ui.card} min-h-[698px] border border-solid border-(--ds-border)`}>
            {selectedPanel}
          </section>
        )}
      </div>
      <Modal
        open={detailOpen && !sidePanel}
        centered
        width={483}
        getContainer={getContainer}
        onCancel={() => select(undefined)}
        closable={false}
        footer={null}
        destroyOnHidden
        className={ui.modal}
      >
        {!sidePanel && selectedPanel}
      </Modal>
      {selected && action !== 'detail' && (
        <MemberDecision
          key={`${selected.id}:${action}`}
          source={source}
          userId={selected.id}
          action={action}
          onClose={() => select(undefined)}
          onChanged={changed}
        />
      )}
      <Modal
        open={historyOpen}
        title={pending ? '처리 이력' : '권한 변경 이력'}
        getContainer={getContainer}
        onCancel={() => showHistory(false)}
        footer={
          <button className={ui.button} onClick={() => showHistory(false)}>
            확인
          </button>
        }
      >
        <p className="mb-4 text-sm text-(--ds-secondary)">
          전체 이력 조회 API는 아직 연결되지 않았습니다. 이 화면에서 처리한 결과만 표시합니다.
        </p>
        {history.length ? (
          <ul className="grid gap-3">
            {history.map((item, index) => (
              <li key={`${item.at}:${index}`}>
                {item.name} · {item.action}
              </li>
            ))}
          </ul>
        ) : (
          <FeedbackState state="empty" title="이 화면에서 처리한 내역이 없습니다." />
        )}
      </Modal>
    </div>
  );
}

function MemberPanel({ source, userId, onClose }: { source: LeaderDataSource; userId: string; onClose: () => void }) {
  const labels = useLabels();
  const result = useAsyncLoad((signal) => source.user(userId, signal), [source, userId]);
  const user = result.data;
  return (
    <div className="grid gap-6">
      <button className={ui.back} aria-label="구성원 상세 닫기" onClick={onClose}>
        <LeaderIcon name="back" />
      </button>
      <h2>권한 정보</h2>
      <AsyncLoadState {...result} />
      {user && (
        <>
          <div className="grid gap-1 rounded-md bg-(--ds-brandTintOnSurface) p-3">
            <strong className="text-sm">{user.name}</strong>
            <span className="text-xs text-(--ds-secondary)">{user.email}</span>
          </div>
          <label className="grid gap-2 text-xs font-bold">
            소속 조직
            <input readOnly className={ui.control} value={labels.org(user.orgUnitId)} />
          </label>
          <fieldset className="m-0 grid gap-3 border-0 p-0">
            <legend className="mb-2 text-xs font-bold">부여 역할</legend>
            <div className="flex flex-wrap gap-2">
              {Object.entries(roleNames).map(([role, label]) => (
                <span
                  key={role}
                  className={`${ui.button} ${user.roles.some((item) => item.role === role) ? 'border-(--ds-brand)! bg-(--ds-brandTintOnSurface)!' : ''}`}
                >
                  {user.roles.some((item) => item.role === role) ? '◉' : '○'} {label}
                </span>
              ))}
            </div>
          </fieldset>
          <label className="grid gap-2 text-xs font-bold">
            접근 영역
            <input readOnly className={ui.control} value={user.areaIds.map(labels.area).join(' · ') || '영역 미배정'} />
          </label>
          <p className="text-xs text-(--ds-secondary)">기존 사용자의 역할·권한 변경은 관리자에게 요청해 주세요.</p>
        </>
      )}
    </div>
  );
}

function MemberDecision({
  source,
  userId,
  action,
  onClose,
  onChanged,
}: {
  source: LeaderDataSource;
  userId: string;
  action: 'approve' | 'reject';
  onClose: () => void;
  onChanged: (message: string) => void;
}) {
  const { getContainer } = useDesignSystem();
  const labels = useLabels();
  const result = useAsyncLoad((signal) => source.user(userId, signal), [source, userId]);
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState(false);
  const lock = useRef(false);
  const user = result.data;
  async function save() {
    if (!user || user.status !== 'PENDING' || lock.current || (action === 'reject' && !reason.trim())) return;
    lock.current = true;
    setSaving(true);
    setError('');
    try {
      if (action === 'approve') {
        if (!user.orgUnitId) throw new Error('소속 조직이 없어 승인할 수 없습니다. 사전등록 정보를 확인해 주세요.');
        await source.approve(user.id, {
          version: user.version,
          orgUnitId: user.orgUnitId,
          areaIds: user.areaIds,
          roles: [{ role: 'ASSIGNEE', scopeType: 'ORG_UNIT', scopeId: user.orgUnitId }],
        });
        setSuccess(true);
      } else {
        await source.reject(user.id, reason, user.version);
        onChanged('거절 사유를 저장했습니다.');
      }
    } catch (error) {
      setError(error instanceof Error ? error.message : '저장하지 못했습니다.');
      if (error instanceof ApiError && error.status === 409) result.retry();
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }
  const close = () => (success ? onChanged('승인이 완료되었습니다.') : onClose());
  return (
    <Modal
      open
      centered
      width={483}
      getContainer={getContainer}
      onCancel={saving ? undefined : close}
      closable={false}
      mask={{ closable: !saving }}
      keyboard={!saving}
      footer={null}
      className={ui.modal}
    >
      <div className="grid gap-6">
        {success ? (
          <h2 className="m-0 text-xl font-extrabold leading-8">승인이 완료되었습니다.</h2>
        ) : (
          <>
            <button className={ui.back} disabled={saving} aria-label="검토 닫기" onClick={close}>
              <LeaderIcon name="back" />
            </button>
            <LeaderBadge danger={action === 'reject'}>
              {action === 'reject' ? '거절 검토' : '가입 승인 검토'}
            </LeaderBadge>
          </>
        )}
        <AsyncLoadState {...result} />
        {error && <Alert type="error" title={error} />}
        {user && (
          <>
            <div className="grid gap-4 rounded-xl bg-(--ds-brandTintOnSurface) p-4">
              <strong className="text-base">
                {success ? '승인 내역' : action === 'reject' ? '거절 내역' : '신청 내역'}
              </strong>
              <div className="flex gap-1">
                <LeaderAvatar />
                <div className="grid gap-2">
                  <strong className="text-sm">{user.name}</strong>
                  <span className="text-xs">
                    {labels.org(user.orgUnitId)} / {user.areaIds.map(labels.area).join(' · ') || '영역 미배정'} / 담당자
                  </span>
                </div>
              </div>
            </div>
            {success ? (
              <button className={`${ui.button} w-full`} onClick={close}>
                확인
              </button>
            ) : (
              <>
                {action === 'reject' ? (
                  <>
                    <label className="grid gap-2 text-xs font-bold" htmlFor="leader-reject-reason">
                      거절 사유 *
                      <Input
                        id="leader-reject-reason"
                        className="h-10 [[data-theme=dark]_&]:bg-(--ds-subtle)"
                        value={reason}
                        maxLength={2000}
                        disabled={saving}
                        onChange={(event) => setReason(event.target.value)}
                      />
                    </label>
                    <p className="text-xs text-(--ds-secondary)">거절 사유는 신청자에게 표시됩니다.</p>
                  </>
                ) : (
                  <p className="text-xs text-(--ds-secondary)">
                    사전등록된 소속·영역을 유지하고 담당자 역할로 승인합니다.
                  </p>
                )}
                <button
                  className={`${action === 'reject' ? `${ui.button} border-(--ds-danger)! text-(--ds-danger)!` : ui.primary} w-full`}
                  disabled={saving || user.status !== 'PENDING' || (action === 'reject' && !reason.trim())}
                  onClick={save}
                >
                  {saving ? '저장 중…' : action === 'reject' ? '사유 저장' : '승인'}
                </button>
                {user.status !== 'PENDING' && (
                  <p className="text-xs" role="status">
                    이미 처리된 신청입니다. 목록을 다시 조회해 주세요.
                  </p>
                )}
              </>
            )}
          </>
        )}
      </div>
    </Modal>
  );
}
