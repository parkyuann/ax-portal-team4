import type { Application, AuthContext, AuthDialog } from './types.ts';
import { useRef, useState } from 'react';
import { Alert, Button, Form, Input } from 'antd';
import hourglass from '../../assets/auth/final/fde40.svg';
import back from '../../assets/auth/final/b9830.svg';
import darkBack from '../../assets/auth/final/58a2f.svg';
import darkHourglass from '../../assets/auth/final/095fb.svg';
import cross from '../../assets/auth/final/8f12e.svg';
import infoIcon from '../../assets/auth/info.svg';
import refreshIcon from '../../assets/auth/final/55086.svg';
import { authApi, getDestination } from './authApi.ts';
import { info } from './AuthLayout.tsx';
import { authUi } from './authStyles.ts';
import { ApiError } from '../../shared/api/http.ts';
function formatDate(value?: string | null) {
  if (!value || Number.isNaN(new Date(value).getTime())) return '정보 확인 중';
  return new Intl.DateTimeFormat('ko-KR', {
    timeZone: 'Asia/Seoul',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(new Date(value));
}
function Detail({ label, value }: { label: string; value?: string | null }) {
  return (
    <Form.Item className="m-0! min-w-0 first:w-fit first:max-w-full first:[&_input]:w-[max(92px,6em)]!" label={label}>
      <Input
        className={`${authUi.input} cursor-default!`}
        value={value || ''}
        readOnly
        placeholder="정보 확인 중"
        aria-label={label}
      />
    </Form.Item>
  );
}
export function ApprovalPage({
  context,
  application,
  busy,
  onRefresh,
  onInfo,
  notice,
  onSessionExpired,
  onBack,
  dark = false,
}: {
  context: AuthContext;
  application: Application | null;
  busy: boolean;
  onRefresh: () => void | Promise<void>;
  onInfo: (dialog: AuthDialog) => void;
  notice?: string;
  onSessionExpired: () => void;
  onBack?: () => void;
  dark?: boolean;
}) {
  const user = context.user;
  const state = getDestination(context);
  const rejected = state === 'REJECTED';
  const pending = state === 'PENDING';
  const [submitting, setSubmitting] = useState(false);
  const submitLock = useRef(false);
  const [error, setError] = useState('');
  async function reapply() {
    if (submitLock.current || busy || !application) return;
    submitLock.current = true;
    setSubmitting(true);
    setError('');
    try {
      await authApi.config();
      await authApi.reapply({ version: application.version });
      await onRefresh();
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        onSessionExpired();
        return;
      }
      if (err instanceof ApiError && err.status === 409) {
        setError('가입 상태가 변경되어 최신 상태를 조회합니다.');
        await onRefresh();
      } else setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
    } finally {
      submitLock.current = false;
      setSubmitting(false);
    }
  }
  const title = pending
    ? '조직의 승인을 기다리고 있어요'
    : rejected
      ? '가입 신청이 승인되지 않았어요'
      : state === 'WORKSPACE'
        ? '가입 승인이 완료되었어요'
        : state === 'UNASSIGNED'
          ? '역할 배정을 기다리고 있어요'
          : '계정 이용이 중지되었어요';
  return (
    <div
      className={`mt-[calc(104*var(--auth-scale))] flex flex-col items-center max-[800px]:mt-0 ${pending ? 'min-[801px]:in-data-[theme=dark]:mt-[calc(68*var(--auth-scale))]' : ''}`}
    >
      <div className="hidden">
        <h1>가입 신청 상태를 확인하세요</h1>
        <p>로그인이 완료되었습니다. 조직의 승인 후 업무 공간을 이용할 수 있습니다.</p>
      </div>
      <section
        className={`approval-card ${authUi.card} min-h-0 gap-[calc(24*var(--auth-scale))] max-[800px]:gap-4 max-[360px]:p-5`}
        aria-labelledby="approval-title"
      >
        <Button
          type="text"
          className="size-[30px]! self-start p-0! max-[800px]:size-11!"
          aria-label="로그인 화면으로 돌아가기"
          onClick={onBack}
          disabled={busy || submitting}
        >
          <img src={dark ? darkBack : back} alt="" width="30" height="30" />
        </Button>
        <div className="flex items-start justify-between">
          <span
            className={`inline-flex rounded px-2 py-[3px] text-[length:calc(14*var(--auth-scale))] leading-normal font-bold ${rejected || state === 'INACTIVE' ? 'bg-[var(--auth-danger-tag-bg)] text-[var(--auth-danger)]' : 'bg-[var(--auth-tag-bg)] text-[var(--auth-tag-text)]'}`}
          >
            {pending
              ? '승인 대기'
              : rejected
                ? '가입 거절'
                : state === 'WORKSPACE'
                  ? '승인 완료'
                  : state === 'UNASSIGNED'
                    ? '역할 배정 대기'
                    : '이용 중지'}
          </span>
          <img
            src={rejected || state === 'INACTIVE' ? cross : dark ? darkHourglass : hourglass}
            alt=""
            width={dark && !rejected && state !== 'INACTIVE' ? 30 : 28}
            height={dark && !rejected && state !== 'INACTIVE' ? 30 : 28}
          />
        </div>
        <h2
          id="approval-title"
          className="text-[length:calc(28*var(--auth-scale))] leading-[1.4286] font-bold tracking-[-.03em] [word-break:keep-all] max-[800px]:text-[22px]"
        >
          {title}
        </h2>
        <p className="text-[length:calc(14*var(--auth-scale))] leading-[1.5714] text-[var(--auth-muted)] [word-break:keep-all]">
          {pending
            ? '소속과 요청 역할을 확인 중입니다. 승인되면 포털 알림과 업무 공간에서 확인할 수 있습니다.'
            : rejected
              ? '아래 사유를 확인해 관리자에게 문의해 주세요.'
              : state === 'WORKSPACE'
                ? '업무 공간을 이용할 수 있는 계정입니다. 업무 홈 화면은 후속 구현 예정입니다.'
                : state === 'UNASSIGNED'
                  ? '업무 화면에 진입하려면 관리자의 역할 지정이 필요합니다.'
                  : '관리자에게 계정 상태를 확인해 주세요.'}
        </p>
        {rejected ? (
          <>
            <div className="flex min-h-[calc(167*var(--auth-scale))] flex-col justify-between gap-2 rounded-lg bg-[var(--auth-danger-bg)] p-5 text-[length:calc(16*var(--auth-scale))] leading-normal">
              <strong className="text-[length:calc(14*var(--auth-scale))] text-[var(--auth-danger)]">거절 사유</strong>
              <p>{application?.rejectionReason || '거절 사유는 관리자에게 문의해 주세요.'}</p>
              <small className={authUi.caption}>
                처리 일시{'\u3000'}
                {formatDate(application?.reviewedAt)}
              </small>
            </div>
            <p className={authUi.caption}>재신청해도 이전 신청 및 처리 이력은 유지됩니다.</p>
            <details className="w-full text-xs text-[var(--auth-muted)]">
              <summary className="cursor-pointer">가입 재신청</summary>
              <p className="my-4">
                소속과 요청 역할은 사전등록 정보를 사용합니다. 수정이 필요하면 관리자에게 문의해 주세요.
              </p>
              {error && <Alert title={error} type="error" showIcon />}
              <Button
                className={authUi.primaryButton}
                type="primary"
                onClick={reapply}
                loading={submitting}
                disabled={busy || !application}
              >
                재신청
              </Button>
            </details>
            <div className={`${authUi.actions} in-data-[theme=dark]:justify-end`}>
              <Button className={authUi.secondaryButton} onClick={() => onInfo(info.support)}>
                관리자에게 문의
              </Button>
            </div>
          </>
        ) : (
          <>
            <Form
              component="div"
              layout="vertical"
              size="middle"
              requiredMark={false}
              className={`[--auth-input:var(--auth-readonly)] in-data-[theme=dark]:[--auth-input-border:var(--auth-readonly)] grid w-full max-w-[calc(364*var(--auth-scale))] grid-cols-1 gap-[calc(24*var(--auth-scale))] max-[800px]:max-w-full in-data-[theme=dark]:max-w-none ${authUi.formLabels}`}
            >
              <Detail label="이름" value={user.name} />
              <Detail label="메일 주소" value={user.email} />
            </Form>
            <p className={authUi.caption}>
              신청 일시{'\u3000'}
              {formatDate(application?.appliedAt)}
            </p>
            {!pending && state !== 'WORKSPACE' && (
              <div className="flex items-center gap-2.5 rounded-md bg-[var(--auth-note)] p-3.5 text-[var(--auth-note-text)] text-[13px] leading-normal">
                <img src={infoIcon} alt="" width="18" height="18" />
                <p>아직 업무 데이터에 접근할 수 없습니다.</p>
              </div>
            )}
          </>
        )}
        {!rejected && (
          <div className={authUi.actions}>
            <Button
              className={authUi.primaryButton}
              type="primary"
              loading={busy}
              onClick={onRefresh}
              icon={<img src={refreshIcon} alt="" width="16" height="16" />}
            >
              상태 새로고침
            </Button>
            <Button className={authUi.secondaryButton} onClick={() => onInfo(info.support)}>
              관리자에게 문의
            </Button>
          </div>
        )}
        {notice && (
          <p className="min-h-[18px] text-xs text-[var(--auth-muted)]" role="status">
            {notice}
          </p>
        )}
      </section>
      <button className="hidden" onClick={() => onInfo(info.support)}>
        가입 관련 문의 · 관리자에게 문의
      </button>
    </div>
  );
}
