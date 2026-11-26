import { useEffect, useImperativeHandle, useLayoutEffect, useRef, useState } from 'react';
import type { Ref } from 'react';
import { Alert, Button, Modal, Select } from 'antd';
import { CalendarDateField, useDesignSystem } from '../design-system/index.ts';
import { validateDelegation } from './accountTypes.ts';
import { listNotifications, readNotifications } from './notificationApi.ts';
import type { AccountMenuData, AccountNotification, DelegationDraft } from './accountTypes.ts';
import bell from './assets/notification-bell.svg';
import face from './assets/lion-face.png';
import downLight from './assets/chevron-down-light.svg';
import downDark from './assets/chevron-down-dark.svg';
import closeIcon from './assets/account/close.svg';
import approvedIcon from './assets/account/approved.svg';
import announcementIcon from './assets/account/announcement.svg';
import delegateIcon from './assets/account/delegate.svg';
import assignedIcon from './assets/account/assigned.svg';
import externalIcon from './assets/account/external.svg';
import backIcon from './assets/account/back.svg';
import userIcon from './assets/account/user.svg';
import infoIcon from './assets/account/info.svg';
import delegateDown from './assets/account/down.svg';

const button =
  'inline-flex h-[38px] items-center justify-center rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-3.5 text-[13px]! font-bold! text-(--ds-text)';
const kinds = {
  approved: { title: '승인 완료', icon: approvedIcon },
  announcement: { title: '기간 공지', icon: announcementIcon },
  delegate: { title: '대리 업무', icon: delegateIcon },
  assigned: { title: '업무 배정', icon: assignedIcon },
};
interface Option {
  value: string;
  label: string;
}
export interface AccountControlsProps {
  userName?: string;
  userEmail?: string;
  organizationName?: string;
  businessName?: string;
  roles: Option[];
  roleId?: string;
  onRoleChange?: (id: string) => void;
  onLogout?: () => void;
  notificationUserId?: string;
  notificationItems?: AccountNotification[];
  data?: AccountMenuData;
  openAccountInfo?: Ref<(trigger: HTMLButtonElement) => void>;
  onReadNotifications?: (ids: string[]) => Promise<void>;
  onSaveDelegation?: (draft: DelegationDraft) => Promise<void>;
}

export function AccountControls({
  userName = '사용자',
  userEmail,
  organizationName,
  businessName,
  roles,
  roleId,
  onRoleChange,
  onLogout,
  notificationUserId,
  notificationItems = [],
  data,
  onReadNotifications,
  onSaveDelegation,
  openAccountInfo,
}: AccountControlsProps) {
  const { resolvedMode, getContainer } = useDesignSystem();
  const [open, setOpen] = useState<'profile' | 'notifications' | 'info' | 'delegation' | null>(null);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [readIds, setReadIds] = useState<string[]>([]);
  const [notice, setNotice] = useState('');
  const [marking, setMarking] = useState(false);
  const [page, setPage] = useState(1);
  const [refresh, setRefresh] = useState(0);
  const [inbox, setInbox] = useState<Awaited<ReturnType<typeof listNotifications>>>();
  const [inboxStatus, setInboxStatus] = useState<'loading' | 'ready' | 'error'>('loading');
  const lock = useRef(false);
  const root = useRef<HTMLDivElement>(null);
  const profileButton = useRef<HTMLButtonElement>(null);
  const infoTrigger = useRef<HTMLButtonElement>(null);
  useImperativeHandle(
    openAccountInfo,
    () => (trigger) => {
      infoTrigger.current = trigger;
      setOpen('info');
    },
    [],
  );
  const notificationButton = useRef<HTMLButtonElement>(null);
  const notificationDialog = useRef<HTMLElement>(null);
  const live = Boolean(notificationUserId);
  useEffect(() => {
    if (!live || marking) return;
    const controller = new AbortController();
    setInboxStatus('loading');
    listNotifications(page, unreadOnly, controller.signal)
      .then((result) => {
        if (controller.signal.aborted) return;
        setInbox(result);
        setInboxStatus('ready');
      })
      .catch(() => {
        if (!controller.signal.aborted) setInboxStatus('error');
      });
    return () => controller.abort();
    // 패널을 열 때(refresh 증가)만 다시 받는다. 닫을 때는 조회하지 않는다.
  }, [live, page, unreadOnly, refresh, marking]);
  const items = live ? (inbox?.items ?? []) : (data?.notifications ?? notificationItems);
  const notificationsEmpty = items.length === 0;
  const unread = items.filter((item) => !item.read && !readIds.includes(item.id));
  const unreadCount = live ? (inbox?.unreadCount ?? 0) : unread.length;
  const visible = unreadOnly ? unread : items;
  function showUnread(onlyUnread: boolean) {
    setPage(1);
    setUnreadOnly(onlyUnread);
  }
  const activeRole = roles.find((role) => role.value === roleId);
  useLayoutEffect(() => {
    if (open !== 'notifications') return;
    const container = root.current!;
    const trigger = notificationButton.current!;
    const dialog = notificationDialog.current!;

    function positionDialog() {
      const controls = container.getBoundingClientRect();
      const button = trigger.getBoundingClientRect();
      const left = Math.max(
        12,
        Math.min(controls.right, document.documentElement.clientWidth - 12) - dialog.offsetWidth,
      );
      dialog.style.left = `${left - controls.left}px`;
      dialog.style.top = `${button.bottom - controls.top + 10}px`;
      dialog.style.setProperty('--notification-pointer-left', `${button.left + button.width / 2 - left}px`);
    }

    positionDialog();
    const observer = new ResizeObserver(positionDialog);
    observer.observe(container);
    observer.observe(trigger);
    observer.observe(dialog);
    window.addEventListener('resize', positionDialog);
    return () => {
      observer.disconnect();
      window.removeEventListener('resize', positionDialog);
    };
  }, [open]);
  useEffect(() => {
    if (open !== 'profile' && open !== 'notifications') return;
    function outside(event: PointerEvent) {
      if (!root.current?.contains(event.target as Node)) setOpen(null);
    }
    function escape(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(null);
        (open === 'profile' ? profileButton : notificationButton).current?.focus();
      }
    }
    document.addEventListener('pointerdown', outside);
    document.addEventListener('keydown', escape);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('keydown', escape);
    };
  }, [open]);
  async function markRead(ids?: string[]) {
    if (lock.current || (live ? inboxStatus !== 'ready' : !ids?.length)) return;
    lock.current = true;
    setMarking(true);
    setNotice('');
    try {
      if (live) {
        await readNotifications(ids);
        setPage(1);
        return;
      }
      if (!ids) return;
      if (onReadNotifications) await onReadNotifications(ids);
      setReadIds((previous) => [...new Set([...previous, ...ids])]);
      if (!onReadNotifications) setNotice('읽음 상태는 이 화면에서만 유지됩니다.');
    } catch {
      setNotice('읽음 상태를 저장하지 못했습니다. 다시 시도해 주세요.');
    } finally {
      lock.current = false;
      setMarking(false);
    }
  }
  const closeNotifications = () => {
    setOpen(null);
    notificationButton.current?.focus();
  };
  return (
    <div ref={root} className="account-controls relative flex min-w-0 items-center gap-4 max-[1100px]:gap-2">
      <button
        ref={notificationButton}
        type="button"
        aria-label="알림함"
        aria-description={`읽지 않은 알림 ${unreadCount}개`}
        aria-haspopup="dialog"
        aria-expanded={open === 'notifications'}
        onClick={() => {
          if (open !== 'notifications') setRefresh((value) => value + 1);
          setOpen((value) => (value === 'notifications' ? null : 'notifications'));
        }}
        className="inline-flex shrink-0 items-center border-0 bg-transparent p-0 max-sm:min-h-11"
      >
        <img src={bell} alt="" className="block shrink-0" />
        <span
          aria-hidden="true"
          className="shrink-0 rounded-sm bg-(--ds-brandTintOnSurface) px-2 py-[3px] font-['Noto_Sans_KR',sans-serif] text-[11px] leading-[1.5] font-bold whitespace-nowrap text-(--ds-link)"
        >
          {unreadCount}
        </span>
      </button>
      <span className="h-6 w-px bg-(--ds-border)" />
      <button
        ref={profileButton}
        type="button"
        aria-label={`${userName} 프로필 메뉴`}
        aria-haspopup="menu"
        aria-expanded={open === 'profile'}
        onClick={() => setOpen((value) => (value === 'profile' ? null : 'profile'))}
        className="flex items-center gap-2 border-0 bg-transparent p-0 text-base! font-bold! text-(--ds-text)"
      >
        <span className="relative size-[22px] overflow-hidden rounded-full bg-(--ds-subtle)">
          <img src={face} alt="" className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none" />
        </span>
        <span className="max-w-40 truncate max-[1100px]:max-w-16 max-sm:sr-only">{userName}</span>
        <img src={resolvedMode === 'dark' ? downDark : downLight} alt="" />
      </button>
      {open === 'profile' && (
        <div
          role="menu"
          aria-label="프로필 메뉴"
          className="absolute top-full right-0 z-50 mt-4 grid w-[148px] max-w-[calc(100vw-96px)] gap-1 bg-(--ds-overlay) p-3 shadow-(--ds-overlayShadow)"
        >
          <button
            role="menuitem"
            className="border-0 bg-transparent p-0 text-left text-base! font-semibold! leading-[22px]! text-(--ds-text) hover:text-(--ds-link)"
            onClick={() => {
              infoTrigger.current = profileButton.current;
              setOpen('info');
            }}
          >
            내 정보
          </button>
          <span className="h-px bg-(--ds-border)" />
          <button
            role="menuitem"
            className="border-0 bg-transparent p-0 text-left text-base! font-semibold! leading-[22px]! text-(--ds-text) hover:text-(--ds-link)"
            onClick={() => setOpen('delegation')}
          >
            부재 대리 지정
          </button>
        </div>
      )}
      {open === 'notifications' && (
        <section
          ref={notificationDialog}
          role="dialog"
          aria-label="알림함"
          className={`absolute z-50 max-sm:fixed! max-sm:inset-0! max-sm:h-dvh max-sm:max-h-none! max-sm:w-full! max-sm:max-w-none! max-sm:rounded-none! flex max-h-[min(540px,calc(100svh-110px))] w-96 max-w-[calc(100vw-24px)] flex-col rounded-xl bg-(--ds-overlay) pt-5 ${notificationsEmpty ? 'text-(--ds-overlayText)' : 'text-(--ds-text)'} shadow-(--ds-overlayShadow)`}
        >
          <span
            aria-hidden="true"
            className="pointer-events-none absolute -top-2 max-sm:hidden left-(--notification-pointer-left) h-[9px] w-4 -translate-x-1/2 bg-(--ds-overlay) [clip-path:polygon(50%_0,100%_100%,0_100%)]"
          />
          <div className="mb-3 grid shrink-0 gap-3 px-4 sm:px-6">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <h2 className="m-0 text-xl leading-[30px] font-extrabold">알림함</h2>
                {!notificationsEmpty && (
                  <span className="rounded bg-(--ds-brandTintOnSurface) px-2 py-[3px] text-xs font-bold text-(--ds-link)">
                    새 알림 {unreadCount}
                  </span>
                )}
              </div>
              <button className="border-0 bg-transparent p-0" aria-label="알림함 닫기" onClick={closeNotifications}>
                <img src={closeIcon} alt="" />
              </button>
            </div>
            <div className="flex items-center justify-between">
              <div className="flex gap-3">
                <button
                  className={`border-0 bg-transparent p-0 text-[13px]! ${unreadOnly ? 'text-(--ds-muted)' : 'font-bold! text-(--ds-text)'}`}
                  aria-pressed={!unreadOnly}
                  onClick={() => showUnread(false)}
                >
                  전체
                </button>
                <button
                  className={`border-0 bg-transparent p-0 text-[13px]! ${unreadOnly ? 'font-bold! text-(--ds-text)' : 'text-(--ds-muted)'}`}
                  aria-pressed={unreadOnly}
                  onClick={() => showUnread(true)}
                >
                  읽지 않음 {unreadCount}
                </button>
              </div>
              <button
                className="border-0 bg-transparent p-0 text-xs! text-(--ds-muted)"
                disabled={marking || !unreadCount || (live && inboxStatus !== 'ready')}
                onClick={() => void markRead(live ? undefined : unread.map((item) => item.id))}
              >
                모두 읽음
              </button>
            </div>
          </div>
          <div className="min-h-0 overflow-y-auto border-0 border-t border-solid border-(--ds-border) [scrollbar-width:thin] max-sm:flex max-sm:flex-1 max-sm:flex-col max-sm:[&>*]:shrink-0">
            {notice && (
              <p role="status" className="m-0 px-8 pb-3 text-xs text-(--ds-secondary)">
                {notice}
              </p>
            )}
            {live && inboxStatus === 'loading' ? (
              <p role="status" className="px-8 py-4 text-sm">
                알림을 불러오는 중입니다.
              </p>
            ) : live && inboxStatus === 'error' ? (
              <div role="status" className="px-8 py-4 text-sm">
                알림을 불러오지 못했습니다.{' '}
                <Button size="small" onClick={() => setRefresh((value) => value + 1)}>
                  다시 시도
                </Button>
              </div>
            ) : visible.length ? (
              visible.map((item) => {
                const kind = kinds[item.kind ?? 'assigned'];
                const isUnread = !item.read && !readIds.includes(item.id);
                return (
                  <button
                    key={item.id}
                    type="button"
                    disabled={marking || (live && !isUnread)}
                    onClick={() => void markRead([item.id])}
                    className={`flex w-full items-start gap-4 border-0 border-b border-solid border-(--ds-border) px-8 py-4 text-left text-(--ds-text) ${isUnread ? 'bg-(--ds-brandTintOnSurface)' : 'bg-(--ds-overlay)'}`}
                  >
                    <span className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-(--ds-brandTintOnSurface)">
                      <img src={kind.icon} alt="" />
                    </span>
                    <span className="grid min-w-0 flex-1 gap-1.5">
                      <strong className="text-[11px] text-(--ds-link)">{kind.title} · 포털 알림</strong>
                      <strong className="text-sm">{item.title}</strong>
                      {item.description && (
                        <span className="text-xs leading-[18px] text-(--ds-muted)">{item.description}</span>
                      )}
                    </span>
                    <span className="flex shrink-0 items-start gap-2">
                      <span className="text-[11px] text-(--ds-muted)">{item.time}</span>
                      {isUnread && <span className="mt-1 size-1.5 rounded bg-(--ds-brand)" />}
                    </span>
                  </button>
                );
              })
            ) : live ? (
              <p className="m-0 border-0 border-b border-solid border-(--ds-border) px-8 py-8 text-center text-sm text-(--ds-secondary)">
                {unreadOnly ? '읽지 않은 알림이 없습니다.' : '표시할 알림이 없습니다.'}
              </p>
            ) : notificationsEmpty ? (
              <div className="box-border h-28 border-0 border-b border-solid border-(--ds-border)">
                <p className="sr-only">표시할 알림이 없습니다.</p>
              </div>
            ) : (
              <p className="m-0 border-0 border-b border-solid border-(--ds-border) px-8 py-8 text-center text-sm text-(--ds-secondary)">
                읽지 않은 알림이 없습니다.
              </p>
            )}
            {live && inboxStatus === 'ready' && inbox && (inbox.totalPages > 1 || page > 1) && (
              <nav aria-label="알림 페이지" className="flex items-center justify-center gap-3 py-3 text-xs">
                <Button size="small" disabled={marking || page === 1} onClick={() => setPage((value) => value - 1)}>
                  이전
                </Button>
                <span>
                  {page} / {Math.max(page, inbox.totalPages)}
                </span>
                <Button
                  size="small"
                  disabled={marking || page >= inbox.totalPages}
                  onClick={() => setPage((value) => value + 1)}
                >
                  다음
                </Button>
              </nav>
            )}
            <div className="grid gap-3 bg-(--ds-workspace) px-8 py-4 sm:rounded-b-xl max-sm:mt-auto max-sm:px-6">
              <strong className="flex items-center gap-2 text-xs">
                <img src={externalIcon} alt="" />
                Slack · 외부 배치 알림
              </strong>
              <p className="m-0 text-xs leading-[18px] text-(--ds-secondary)">
                마감 임박·지남 업무를 묶어 Slack으로 발송합니다.
                <br />
                포털 알림의 실시간 수신 및 읽음 상태와는 별개입니다.
              </p>
              {data?.lastSlackBatch && (
                <p className="m-0 text-[11px] text-(--ds-secondary)">
                  최근 배치 발송 {data.lastSlackBatch} · 외부 채널에서 확인
                </p>
              )}
            </div>
          </div>
        </section>
      )}
      <Modal
        open={open === 'info'}
        title="내 정보"
        centered
        width={480}
        closable={false}
        getContainer={getContainer}
        onCancel={() => setOpen(null)}
        afterClose={() => (infoTrigger.current?.offsetWidth ? infoTrigger.current : profileButton.current)?.focus()}
        footer={
          <div className="flex flex-wrap items-center justify-between gap-3 border-0 border-t border-solid border-(--ds-border) pt-4">
            <div>
              {onLogout && (
                <Button danger type="text" onClick={onLogout}>
                  로그아웃
                </Button>
              )}
            </div>
            <Button onClick={() => setOpen(null)}>닫기</Button>
          </div>
        }
      >
        <div className="grid gap-3 py-2 text-sm">
          <section
            aria-label="로그인 정보"
            className="grid gap-2 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-4"
          >
            <h3 className="text-xs font-semibold text-(--ds-secondary)">로그인 정보</h3>
            <p className="text-lg font-bold wrap-anywhere">{userName}</p>
            {userEmail && <p className="wrap-anywhere text-(--ds-secondary)">{userEmail}</p>}
          </section>
          <section
            aria-label="소속 정보"
            className="grid gap-3 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-4"
          >
            <h3 className="text-xs font-semibold text-(--ds-secondary)">소속 정보</h3>
            <dl className="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-x-4 gap-y-2">
              <dt className="text-(--ds-secondary)">사업</dt>
              <dd className="wrap-anywhere">{businessName ?? '배정된 사업 없음'}</dd>
              <dt className="text-(--ds-secondary)">조직</dt>
              <dd className="wrap-anywhere">
                {data?.organization ?? organizationName ?? '소속 정보 없음'}
                {data?.job && ` · ${data.job}`}
              </dd>
              <dt className="text-(--ds-secondary)">역할</dt>
              <dd className="min-w-0">
                {roles.length > 1 ? (
                  <Select
                    aria-label="역할 선택"
                    className="w-full"
                    value={roleId}
                    options={roles}
                    disabled={!onRoleChange}
                    onChange={onRoleChange}
                  />
                ) : (
                  (activeRole?.label ?? '배정된 역할 없음')
                )}
              </dd>
            </dl>
          </section>
        </div>
      </Modal>
      <DelegationDialog
        open={open === 'delegation'}
        userName={userName}
        organizationName={organizationName}
        data={data}
        onClose={() => {
          setOpen(null);
          profileButton.current?.focus();
        }}
        onSave={onSaveDelegation}
      />
    </div>
  );
}

function DelegationDialog({
  open,
  userName,
  organizationName,
  data,
  onClose,
  onSave,
}: {
  open: boolean;
  userName: string;
  organizationName?: string;
  data?: AccountMenuData;
  onClose: () => void;
  onSave?: (draft: DelegationDraft) => Promise<void>;
}) {
  const { getContainer } = useDesignSystem();
  const [draft, setDraft] = useState<DelegationDraft>({ delegateId: '', startDate: '', endDate: '', reason: '' });
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const lock = useRef(false);
  const candidates = data?.candidates ?? [];
  const tasks = (data?.tasks ?? []).filter(
    (task) => draft.startDate && draft.endDate && task.dueDate >= draft.startDate && task.dueDate <= draft.endDate,
  );
  const control =
    'h-[42px] w-full min-w-0 rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-3 text-sm text-(--ds-text) [font-family:inherit]';
  async function save() {
    if (lock.current) return;
    const invalid = validateDelegation(draft, candidates);
    if (invalid) {
      setError(invalid);
      return;
    }
    if (!onSave) {
      setError('대리 지정 저장은 아직 연결되지 않았습니다. 입력 내용은 유지됩니다.');
      return;
    }
    lock.current = true;
    setSaving(true);
    setError('');
    try {
      await onSave(draft);
      onClose();
    } catch {
      setError('저장하지 못했습니다. 입력 내용을 확인하고 다시 시도해 주세요.');
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }
  return (
    <Modal
      open={open}
      title="부재 대리 지정"
      centered
      width={600}
      getContainer={getContainer}
      closable={false}
      onCancel={saving ? undefined : onClose}
      mask={{ closable: !saving }}
      keyboard={!saving}
      footer={null}
      className="[&_.ant-modal-header]:sr-only [&_.ant-modal-container]:rounded-2xl! [&_.ant-modal-container]:p-8! max-sm:[&_.ant-modal-container]:p-5! [&_.ant-modal-body]:max-h-[85svh] [&_.ant-modal-body]:overflow-y-auto"
    >
      <div className="grid gap-6 text-(--ds-text)">
        <button
          aria-label="부재 대리 지정 닫기"
          disabled={saving}
          className="w-fit border-0 bg-transparent p-0"
          onClick={onClose}
        >
          <img src={backIcon} alt="" />
        </button>
        <h2 className="m-0 text-[22px] font-extrabold leading-[33px]">부재 대리 지정</h2>
        <p className="m-0 text-[13px] text-(--ds-secondary)">
          부재 기간에 나를 대신해 업무를 처리할 담당자를 지정합니다.
        </p>
        <div className="flex flex-wrap items-center gap-3 rounded-lg bg-(--ds-subtle) p-4">
          <span className="flex size-6 items-center justify-center rounded-full bg-(--ds-border)">
            <img src={userIcon} alt="" />
          </span>
          <strong className="text-sm">{userName}</strong>
          <span className="text-[13px] text-(--ds-secondary)">
            {data?.organization ?? organizationName ?? '소속 정보 없음'}
            {data?.job && ` / ${data.job}`}
          </span>
        </div>
        <label className="grid gap-2 text-[13px] font-bold">
          대리인 *
          <span className="relative">
            <select
              aria-label="대리인"
              value={draft.delegateId}
              disabled={saving}
              className={`${control} appearance-none pr-10 font-normal`}
              onChange={(event) => setDraft({ ...draft, delegateId: event.target.value })}
            >
              <option value="">대리인을 선택해 주세요.</option>
              {candidates.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name} · {item.organization} · {item.role}
                </option>
              ))}
            </select>
            <img src={delegateDown} alt="" className="pointer-events-none absolute top-[9px] right-3" />
          </span>
        </label>
        <div className="grid grid-cols-2 gap-4 max-[480px]:grid-cols-1">
          {(['startDate', 'endDate'] as const).map((field) => (
            <label key={field} className="grid min-w-0 gap-2 text-[13px] font-bold">
              {field === 'startDate' ? '시작일 *' : '종료일 *'}
              <CalendarDateField
                aria-label={field === 'startDate' ? '시작일' : '종료일'}
                value={draft[field]}
                disabled={saving}
                className="h-[42px] w-full min-w-0 rounded-md"
                onChange={(value) => setDraft((previous) => ({ ...previous, [field]: value }))}
              />
            </label>
          ))}
        </div>
        <label className="grid gap-2 text-[13px] font-bold">
          부재 사유
          <input
            aria-label="부재 사유"
            className={`${control} font-normal`}
            value={draft.reason}
            disabled={saving}
            onChange={(event) => setDraft({ ...draft, reason: event.target.value })}
          />
        </label>
        <section className="grid gap-3">
          <div className="flex items-center justify-between">
            <strong className="text-[13px]">기간 내 대상 업무</strong>
            <span className="rounded bg-(--ds-brandTintOnSurface) px-2 py-[3px] text-xs font-bold text-(--ds-link)">
              {data?.tasks ? `총 ${tasks.length}건` : '조회 준비 중'}
            </span>
          </div>
          {tasks.length ? (
            tasks.map((task) => (
              <p key={task.id} className="m-0 text-[13px] text-(--ds-secondary)">
                {task.title} · {task.dueDate}
              </p>
            ))
          ) : (
            <p className="m-0 text-[13px] text-(--ds-secondary)">
              {data?.tasks
                ? draft.startDate && draft.endDate
                  ? '선택한 기간에 대상 업무가 없습니다.'
                  : '기간을 선택하면 대상 업무를 표시합니다.'
                : '대리인·대상 업무 조회는 아직 연결되지 않았습니다.'}
            </p>
          )}
        </section>
        <div className="flex items-center gap-2.5 rounded-md bg-(--ds-brandTintOnSurface) p-3.5">
          <img src={infoIcon} alt="" />
          <p className="m-0 text-[13px] leading-[20px]">
            대리 처리 이력에는 원 담당자와 실제 처리자가 함께 기록됩니다.
            <br />
            지정 기간이 끝나면 대리가 자동 종료됩니다.
          </p>
        </div>
        {error && <Alert type="warning" title={error} />}
        <div className="flex flex-wrap justify-end gap-3 max-sm:[&>button]:min-h-11">
          <button className={button} disabled={saving} onClick={onClose}>
            취소
          </button>
          <button
            className={`${button} border-(--ds-primary)! bg-(--ds-primary)! text-(--ds-primaryText)!`}
            disabled={saving}
            onClick={() => void save()}
          >
            {saving ? '저장 중…' : '대리 지정 저장'}
          </button>
        </div>
      </div>
    </Modal>
  );
}
