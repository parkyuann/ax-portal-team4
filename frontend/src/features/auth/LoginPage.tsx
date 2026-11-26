import type { LoginValues, AuthDialog } from './types.ts';
import { Alert, Button, Form, Input } from 'antd';
import shield from '../../assets/auth/final/f3c75.svg';
import external from '../../assets/auth/final/9804d.svg';
import { info } from './AuthLayout.tsx';
import { authUi } from './authStyles.ts';

export function LoginPage({
  busy,
  onLogin,
  onInfo,
  error,
  onDismissError,
}: {
  error?: string;
  onDismissError?: () => void;
  busy?: boolean;
  onLogin: (values: LoginValues) => void | Promise<void>;
  onInfo: (dialog: AuthDialog) => void;
}) {
  return (
    <section
      className={`login-panel ${authUi.card} min-h-[calc(810*var(--auth-scale))] max-w-none justify-between gap-9 max-[800px]:min-h-0 max-[800px]:gap-10 max-[360px]:p-5`}
      aria-labelledby="login-title"
    >
      <div className="flex flex-col gap-[calc(24*var(--auth-scale))] max-[800px]:gap-3">
        <div className="flex flex-col gap-[calc(12*var(--auth-scale))]">
          <p className="text-[length:calc(16*var(--auth-scale))] leading-[1.375] font-bold text-(--auth-link)">
            <span className="max-[800px]:hidden">업무의 새로운 연결</span>
            <span className="hidden max-[800px]:inline">로그인</span>
          </p>
          <h2
            id="login-title"
            className="text-[length:calc(40*var(--auth-scale))] leading-[1.3] font-bold tracking-[-.03em] max-[800px]:text-[28px]"
          >
            반갑습니다
          </h2>
          <p className="text-[length:calc(16*var(--auth-scale))] leading-[1.375] text-[var(--auth-muted)] [word-break:keep-all] max-[800px]:text-[13px]">
            계정으로 로그인하고 나에게 배정된 업무를 확인하세요.
          </p>
        </div>
        <Form
          layout="vertical"
          onFinish={onLogin}
          requiredMark={false}
          className={`credentials-form w-full max-w-none ${authUi.formLabels} [&_.ant-form-item]:mb-[calc(24*var(--auth-scale))]! max-[800px]:[&_.ant-form-item]:mb-4! max-[800px]:[&_.ant-form-item-label]:sr-only max-[800px]:[&_.ant-form-item-label]:absolute! max-[800px]:[&_.ant-form-item-label]:size-px! max-[800px]:[&_.ant-form-item-label]:p-0! max-[800px]:[&_input]:text-base! max-[800px]:[&_input::placeholder]:text-(--auth-muted)! max-[800px]:[&_.ant-input-affix-wrapper]:min-h-[50px]`}
          disabled={busy}
        >
          <Form.Item
            label="이름"
            name="name"
            rules={[{ required: true, whitespace: true, message: '이름을 입력해 주세요.' }]}
          >
            <Input className={authUi.input} allowClear autoComplete="name" placeholder="이름" maxLength={200} />
          </Form.Item>
          <Form.Item
            label="메일 주소"
            name="email"
            rules={[{ required: true, type: 'email', message: '올바른 이메일을 입력해 주세요.' }]}
          >
            <Input
              className={authUi.input}
              allowClear
              autoComplete="username"
              type="email"
              placeholder="메일 주소"
              maxLength={254}
            />
          </Form.Item>
          <div className="relative">
            {error && (
              <div className="mb-3" aria-live="polite">
                <Alert className="shadow-md" title={error} type="error" showIcon closable onClose={onDismissError} />
              </div>
            )}
            <Button
              className={`border-(--ds-brand)! bg-(--ds-brand)! text-(--ds-navRailText)! shadow-none! enabled:hover:border-(--ds-brandHover)! enabled:hover:bg-(--ds-brandHover)! h-[calc(52*var(--auth-scale))]! max-[800px]:h-11! max-[800px]:text-sm! rounded-lg! text-[length:calc(18*var(--auth-scale))]! leading-[1.5556]! font-bold! [font-family:var(--ds-font-heading)]!`}
              type="primary"
              block
              htmlType="submit"
              loading={busy}
            >
              로그인
            </Button>
          </div>
        </Form>
        <div className="flex items-start gap-[calc(10*var(--auth-scale))] rounded-lg bg-[var(--auth-note)] p-[calc(16*var(--auth-scale))] max-[800px]:p-2.5">
          <img className="size-[calc(20*var(--auth-scale))]" src={shield} alt="" width="20" height="20" />
          <p className="text-[length:calc(14*var(--auth-scale))] leading-[1.5714] text-[var(--auth-note-text)]">
            처음 로그인하면 소속 조직의 가입 승인이 필요합니다.
          </p>
        </div>
      </div>
      <div className="auth-login-footer flex flex-col items-center gap-[calc(8*var(--auth-scale))]">
        <p className={`${authUi.caption} text-center`}>
          로그인 시{' '}
          <button className={authUi.textLink} onClick={() => onInfo(info.terms)}>
            서비스 이용약관
          </button>{' '}
          및{' '}
          <button className={authUi.textLink} onClick={() => onInfo(info.privacy)}>
            개인정보 처리방침
          </button>
          에 동의한 것으로 간주합니다.
        </p>
        <button
          className="flex items-center justify-center gap-1 border-0 bg-transparent p-0 text-[length:calc(12*var(--auth-scale))]! text-(--auth-link)!"
          onClick={() => onInfo(info.collection)}
        >
          개인정보 수집 및 이용 안내
          <img src={external} alt="" width="16" height="16" />
        </button>
        <details className="text-center text-[length:max(10px,calc(12*var(--auth-scale)))] text-[var(--auth-muted)]">
          <summary className="cursor-pointer">데모 로그인 안내</summary>
          <p className="mt-2">운영 방식은 회사 Google 로그인입니다. 데모 버전에서는 이메일과 이름으로 로그인합니다.</p>
        </details>
      </div>
    </section>
  );
}
