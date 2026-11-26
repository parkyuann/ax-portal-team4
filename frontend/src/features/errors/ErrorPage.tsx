import { Button, Modal } from 'antd';
import { useState } from 'react';
import { paths } from '../auth/authApi.ts';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import expired from './assets/401.webp';
import forbidden from './assets/403.webp';
import missing from './assets/404.webp';
import server from './assets/500.webp';
import mark from './assets/mark.webp';

const screens = {
  401: {
    image: expired,
    title: '로그인이 만료되었어요',
    lines: ['오랫동안 사용하지 않아 안전을 위해 로그아웃되었습니다.', '다시 로그인해 주세요.'],
  },
  403: {
    image: forbidden,
    title: '이 영역에 접근할 수 없습니다',
    lines: [
      '현재 역할 또는 조직·영역 범위를 벗어난 요청입니다.',
      '보호된 데이터는 불러오거나 표시하지 않았습니다.',
      '권한이 필요하면 관리자에게 문의해 주세요.',
    ],
  },
  404: {
    image: missing,
    title: '페이지를 찾을 수 없어요',
    lines: [
      '주소가 잘못 입력되었거나, 페이지가 이동·삭제되었을 수 있습니다.',
      '주소를 다시 확인하거나 홈에서 다시 찾아 주세요.',
    ],
  },
  500: {
    image: server,
    title: '일시적인 문제가 생겼어요.',
    lines: ['입력하신 내용은 저장되지 않았을 수 있어요.', '잠시 후 다시 시도해 주세요.'],
  },
};

export type ErrorStatus = keyof typeof screens;
export type PageFailure = { status: ErrorStatus; occurredAt: Date; requestId?: string };

const timeFormat = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium', timeStyle: 'short', hour12: false });
const button = 'h-[38px]! rounded-md! px-3.5! text-base! font-bold! leading-6! hover:brightness-95';

export function ErrorPage({ status, occurredAt, requestId }: PageFailure) {
  const { resolvedMode } = useDesignSystem();
  const dark = resolvedMode === 'dark';
  const [contactOpen, setContactOpen] = useState(false);
  const screen = screens[status];
  const back = () => {
    if (history.length > 1 && document.referrer && new URL(document.referrer).origin === location.origin)
      history.back();
    else location.assign(paths.workspace);
  };
  const primary = {
    401: { label: '다시 로그인', href: paths.login },
    403: { label: '이전으로', onClick: back },
    404: { label: '홈으로', href: paths.workspace },
    500: { label: '다시 시도', onClick: () => location.reload() },
  }[status];
  const secondary = {
    401: null,
    403: { label: '관리자에게 문의', onClick: () => setContactOpen(true) },
    404: { label: '이전으로', onClick: back },
    500: { label: '홈으로', href: paths.workspace },
  }[status];
  const time = timeFormat.format(occurredAt);
  const detail = {
    401: '마지막 사용 후 4시간, 로그인 후 최대 12시간이 지나면 자동으로 로그아웃됩니다.',
    403: `요청 시각 ${time}`,
    404: `요청 주소 ${location.pathname}`,
    500: `발생 시각 ${time}${requestId ? ` · 요청 번호 ${requestId}` : ''}`,
  }[status];

  return (
    <main
      aria-labelledby="error-title"
      className={`min-h-svh ${dark ? 'bg-(--ds-workspace)' : 'bg-(--ds-brandTintOnPage)'}`}
    >
      <div className="mx-auto grid min-h-svh max-w-[1920px] items-center gap-6 px-6 py-10 min-[1100px]:grid-cols-2 min-[1100px]:gap-16 min-[1100px]:p-16">
        <div
          className={`relative aspect-square w-full max-w-60 justify-self-center overflow-hidden min-[1100px]:max-w-110.75 min-[1100px]:justify-self-end ${status === 404 ? 'aspect-443/399!' : ''}`}
        >
          <img
            src={screen.image}
            alt=""
            className={
              status === 404
                ? 'absolute top-[-5.65%] left-[-0.23%] h-[111.31%] w-[100.45%] max-w-none'
                : 'size-full object-cover'
            }
          />
        </div>
        <div className="flex min-w-0 flex-col items-start gap-6 min-[1100px]:px-6">
          <img src={mark} alt="" className="size-18.75" />
          <p className="text-[64px] leading-none font-bold [font-family:var(--ds-font-latin)] min-[1100px]:text-[80px] min-[1100px]:leading-normal">
            {status}
          </p>
          <h1 id="error-title" className="text-[28px] leading-normal font-extrabold keep-all min-[1100px]:text-[40px]">
            {screen.title}
          </h1>
          <div className="w-full max-w-137.5 text-lg leading-[1.7] text-(--ds-secondary) min-[1100px]:text-2xl">
            {screen.lines.map((line) => (
              <p key={line}>{line}</p>
            ))}
          </div>
          <div className="flex flex-wrap gap-4">
            <Button
              type={dark ? 'default' : 'primary'}
              href={primary.href}
              onClick={primary.onClick}
              className={`${button} ${dark ? 'border-(--ds-brand)! bg-transparent! text-(--ds-link)!' : ''}`}
            >
              {primary.label}
            </Button>
            {secondary && (
              <Button
                href={secondary.href}
                onClick={secondary.onClick}
                className={`${button} border-(--ds-border)! bg-(--ds-workspaceSurface)! text-(--ds-text)!`}
              >
                {secondary.label}
              </Button>
            )}
          </div>
          <p className="text-sm leading-normal wrap-anywhere text-(--ds-secondary)">{detail}</p>
        </div>
      </div>
      <Modal
        title="관리자에게 문의"
        open={contactOpen}
        onCancel={() => setContactOpen(false)}
        footer={<Button onClick={() => setContactOpen(false)}>확인</Button>}
      >
        <p>소속 관리자에게 접근 권한을 요청해 주세요.</p>
        <p>{detail}</p>
      </Modal>
    </main>
  );
}
