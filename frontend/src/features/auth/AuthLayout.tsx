import type { AuthUser, AuthDialog } from './types.ts';
import { Button } from 'antd';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import logo from '../../assets/auth/final/6d4f9.png';
import platform from '../../assets/auth/final/25fec.svg';
import outer from '../../assets/auth/final/e43f3.svg';
import top from '../../assets/auth/final/d3cf9.svg';
import right from '../../assets/auth/final/3c8a2.svg';
import bottom from '../../assets/auth/final/14fd5.svg';
import laptop from '../../assets/auth/final/1ed64.webp';
import character from '../../assets/auth/final/a0fc6.webp';
import laptopBrand from '../../assets/auth/final/5fbe4.svg';
import approvalBrand from '../../assets/auth/final/27d72.svg';
import moon from '../../assets/auth/final/a3e49.svg';
import sun from '../../assets/auth/final/69c8f.svg';
import darkOuter from '../../assets/auth/final/fcdd6.svg';
import darkTop from '../../assets/auth/final/e176a.svg';
import darkRight from '../../assets/auth/final/64436.svg';
import darkBottom from '../../assets/auth/final/f9909.svg';

export const info = {
  support: {
    title: '관리자에게 문의',
    body: '소속 조직의 관리자에게 가입 상태와 회사 계정 이메일을 알려주세요. 공식 문의처는 운영 담당자 확인 후 연결할 예정입니다.',
  },
  privacy: { title: '개인정보 처리방침', body: '개인정보 처리방침은 운영 담당자 확인 후 연결할 예정입니다.' },
  terms: { title: '서비스 이용약관', body: '서비스 이용약관은 운영 담당자 확인 후 연결할 예정입니다.' },
  collection: {
    title: '개인정보 수집 및 이용 안내',
    body: '개인정보 수집 및 이용 안내는 운영 담당자 확인 후 연결할 예정입니다.',
  },
};
export function AuthLayout({
  user,
  busy,
  onLogout,
  children,
}: {
  user?: AuthUser;
  busy?: boolean;
  onLogout: () => void;
  onInfo: (dialog: AuthDialog) => void;
  children: React.ReactNode;
}) {
  const { resolvedMode, setMode } = useDesignSystem();
  const dark = resolvedMode === 'dark';
  return (
    <div
      data-theme={resolvedMode}
      className="auth-final flex min-h-svh w-full flex-row items-stretch bg-[var(--auth-bg)] text-[var(--auth-text)] [font-family:var(--ds-font-body)] [--auth-scale:min(calc(100vw/1440),calc(100svh/1024))] [--auth-art-scale:calc(100vw/1440)] [--auth-art-ratio:calc(100vw/1440px)] [--auth-brand:var(--ds-brand)] [--auth-link:#cf5200] [--auth-bg:#f9f9f9] [--auth-panel:#fff4e8] [--auth-card:#fff] [--auth-text:#121212] [--auth-muted:#657084] [--auth-border:#e0e3e8] [--auth-input:#fff] [--auth-note:#fff4e8] [--auth-danger-bg:#fff0f0] [--auth-danger:#d94d4d] [--auth-input-border:#e0e3e8] [--auth-placeholder:#e0e3e8] [--auth-readonly:#fff] [--auth-secondary:#fff] [--auth-secondary-text:#121212] [--auth-tag-bg:#fff4e8] [--auth-tag-text:var(--auth-brand)] [--auth-danger-tag-bg:#fff0f0] [--auth-note-text:#121212] [--auth-card-padding:calc(32*var(--auth-scale))] [--auth-card-shadow:0_5px_16px_#7c889c0d] data-[theme=dark]:[--auth-bg:#1c1c1c] data-[theme=dark]:[--auth-panel:#181a20] data-[theme=dark]:[--auth-card:#3a3f4b] data-[theme=dark]:[--auth-text:#f9f9f9] data-[theme=dark]:[--auth-muted:#adb2bc] data-[theme=dark]:[--auth-border:#3a3f4b] data-[theme=dark]:[--auth-input:#181a20] data-[theme=dark]:[--auth-input-border:#181a20] data-[theme=dark]:[--auth-placeholder:#3a3f4b] data-[theme=dark]:[--auth-readonly:#24272f] data-[theme=dark]:[--auth-secondary:#24272f] data-[theme=dark]:[--auth-secondary-text:#adb2bc] data-[theme=dark]:[--auth-note:#24272f] data-[theme=dark]:[--auth-note-text:#adb2bc] data-[theme=dark]:[--auth-tag-bg:#181a20] data-[theme=dark]:[--auth-tag-text:#ff6000] data-[theme=dark]:[--auth-danger-bg:#24272f] data-[theme=dark]:[--auth-danger-tag-bg:#181a20] data-[theme=dark]:[--auth-danger:#d93d42] data-[theme=dark]:[--auth-card-padding:calc(48*var(--auth-scale))] data-[theme=dark]:[--auth-card-shadow:none] max-[800px]:flex-col max-[800px]:[--auth-scale:1px]"
    >
      <a
        className="absolute -top-[100px] left-6 z-10 bg-[var(--auth-card)] p-3 text-[var(--auth-text)] focus:top-2.5"
        href="#main-content"
      >
        본문으로 바로가기
      </a>
      <aside
        className="auth-brand-panel relative min-h-[max(100svh,calc(1024*var(--auth-scale)))] w-[53.75%] shrink-0 overflow-hidden bg-[var(--auth-panel)] px-[calc(60*var(--auth-scale))] py-[calc(48*var(--auth-scale))] max-[800px]:min-h-0 max-[800px]:w-full max-[800px]:flex max-[800px]:flex-col max-[800px]:px-6 max-[800px]:pt-14 max-[800px]:pb-[118px] max-[800px]:[--auth-art-scale:calc(clamp(360px,100vw,560px)/1150)] max-[800px]:[--auth-art-ratio:calc(clamp(360px,100vw,560px)/1150px)]"
        aria-labelledby="product-title"
      >
        <div
          className="pointer-events-none absolute top-[calc(-292*var(--auth-art-scale))] left-[51.16%] grid size-[calc(614.905*var(--auth-art-scale))] place-items-center"
          aria-hidden="true"
        >
          <img
            className="max-w-none [transform:rotate(-14.72deg)_scale(var(--auth-art-ratio))]"
            src={dark ? darkOuter : outer}
            alt=""
          />
        </div>
        <div
          className="pointer-events-none absolute top-[calc(-342*var(--auth-art-scale))] left-[67.44%]"
          aria-hidden="true"
        >
          <img
            className="max-w-none origin-top-left [transform:scale(var(--auth-art-ratio))]"
            src={dark ? darkTop : top}
            alt=""
          />
        </div>
        <div
          className="pointer-events-none absolute top-[calc(100%-417*var(--auth-art-scale))] left-[59.11%]"
          aria-hidden="true"
        >
          <img
            className="max-w-none origin-top-left [transform:scale(var(--auth-art-ratio))]"
            src={dark ? darkRight : right}
            alt=""
          />
        </div>
        <div
          className="pointer-events-none absolute bottom-[var(--auth-decoration-bottom)] left-[var(--auth-decoration-left)] [--auth-decoration-bottom:calc(-346.829*var(--auth-art-scale))] [--auth-decoration-left:calc(-187*var(--auth-art-scale))] in-data-[theme=dark]:[--auth-decoration-bottom:calc(-390.349*var(--auth-art-scale))] in-data-[theme=dark]:[--auth-decoration-left:calc(-191*var(--auth-art-scale))] grid h-[calc(714.349*var(--auth-art-scale))] w-[calc(747.627*var(--auth-art-scale))] place-items-center"
          aria-hidden="true"
        >
          <img
            className="max-w-none [transform:rotate(-70.72deg)_skewX(3.05deg)_scale(var(--auth-art-ratio))]"
            src={dark ? darkBottom : bottom}
            alt=""
          />
        </div>
        <header className="relative z-1 flex items-center max-[800px]:mt-2 max-[800px]:text-xl text-[length:calc(24*var(--auth-scale))] leading-[1.3] font-bold [font-family:var(--ds-font-latin)]">
          <img
            className="h-[calc(36*var(--auth-scale))] w-[calc(54*var(--auth-scale))] object-cover"
            src={logo}
            alt=""
          />
          <span>LION TIME System</span>
        </header>
        <section className="auth-product-copy relative z-1 flex h-[calc(579*var(--auth-scale))] flex-col items-start justify-center gap-[calc(24*var(--auth-scale))] max-[800px]:contents">
          <span className="inline-flex items-center max-[800px]:relative max-[800px]:z-1 max-[800px]:-order-1 max-[800px]:w-fit max-[800px]:gap-2 max-[800px]:px-3 max-[800px]:text-xs gap-[calc(13*var(--auth-scale))] rounded-[36px] border-2 border-solid border-[var(--auth-brand)] px-[calc(24*var(--auth-scale))] py-[calc(4*var(--auth-scale))] text-[length:calc(18*var(--auth-scale))] leading-[1.5556] font-bold text-(--ds-brand) [font-family:var(--ds-font-heading)]">
            <img className="size-[calc(20*var(--auth-scale))]" src={platform} alt="" />
            업무 운영 플랫폼
          </span>
          <h1 className="text-[length:calc(48*var(--auth-scale))] leading-[1.3] font-extrabold tracking-[-.04em] [word-break:keep-all] max-[800px]:hidden">
            복잡한 운영은 연결하고,
            <br />
            <em className="text-[var(--auth-brand)] not-italic">중요한 업무</em>에 집중하세요.
          </h1>
          <p className="text-[length:calc(18*var(--auth-scale))] leading-[1.5556] font-bold text-(--auth-muted) [font-family:var(--ds-font-heading)] max-[800px]:relative max-[800px]:z-1 max-[800px]:mt-3 max-[800px]:text-xs">
            담당 업무부터 조직의 진행 현황, 리더 승인까지.
            <br />
            LION TIME System의 모든 업무 흐름을 한 곳에서 관리합니다.
          </p>
        </section>
        <div
          className="auth-illustration absolute right-[calc(41.906*var(--auth-art-scale))] bottom-[calc(57*var(--auth-art-scale))] h-[calc(340*var(--auth-art-scale))] w-[calc(421.094*var(--auth-art-scale))] origin-bottom-right scale-110 max-[800px]:right-5 max-[800px]:bottom-2 max-[800px]:scale-100"
          aria-hidden="true"
        >
          <div className="absolute top-[7.194%] left-0 h-[92.805%] w-full overflow-hidden rounded-[calc(20*var(--auth-art-scale))]">
            <img
              className="auth-laptop-image absolute -top-[64.44%] -left-[3.42%] h-[172.71%] w-[103.48%] max-w-none"
              src={laptop}
              alt=""
            />
            <img
              className="absolute top-[calc(50%-47.23*var(--auth-art-scale))] left-[37.52%] origin-left [transform:translateY(-50%)_scale(var(--auth-art-ratio))] in-data-[theme=dark]:top-[calc(50%-45.23*var(--auth-art-scale))] in-data-[theme=dark]:left-[36.81%]"
              src={laptopBrand}
              alt=""
            />
          </div>
          <div className="absolute top-[1%] left-[59%] h-[24.036%] w-[21.293%] overflow-hidden [transform:rotate(-3.82deg)]">
            <img
              className="absolute -top-[32.78%] -left-[41.06%] h-[213.78%] w-[180.99%] max-w-none"
              src={character}
              alt=""
            />
          </div>
          <img
            className="absolute top-[69.412%] left-[65.5%] origin-top-left in-data-[theme=dark]:top-[69.707%] in-data-[theme=dark]:left-[66.49%] [transform:scale(var(--auth-art-ratio))]"
            src={approvalBrand}
            alt=""
          />
        </div>
      </aside>
      <div className="auth-form-side relative min-w-0 flex-1 px-[calc(56*var(--auth-scale))] py-[calc(36*var(--auth-scale))] max-[800px]:mx-auto max-[800px]:w-full max-[800px]:max-w-xl max-[800px]:px-6 max-[800px]:pt-3 max-[800px]:pb-6">
        <div className="mb-[calc(36*var(--auth-scale))] flex justify-end max-[800px]:mb-3">
          <Button
            type="text"
            className="size-[calc(42*var(--auth-scale))]! min-h-[30px]! min-w-[30px]! rounded-full! border! border-solid! border-[var(--auth-border)]! p-0!"
            onClick={() => setMode(resolvedMode === 'dark' ? 'light' : 'dark')}
            aria-label={resolvedMode === 'dark' ? '라이트모드로 전환' : '다크모드로 전환'}
          >
            <img src={dark ? sun : moon} alt="" width="24" height="24" />
          </Button>
        </div>
        <main id="main-content" className="outline-none" tabIndex={-1} aria-busy={busy}>
          {children}
        </main>
        {user && (
          <Button className="hidden!" onClick={onLogout} loading={busy}>
            로그아웃
          </Button>
        )}
      </div>
    </div>
  );
}
