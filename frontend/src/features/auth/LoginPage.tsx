import type { LoginValues, AuthDialog } from './types.ts';
import { Button, Form, Input } from 'antd';
import check from '../../assets/auth/circle-check.svg';
import shield from '../../assets/auth/shield-check.svg';
import chart from '../../assets/auth/chart.svg';
import shieldMuted from '../../assets/auth/shield-muted.svg';
import { info } from './AuthLayout.tsx';
export function LoginPage({ busy, onLogin, onInfo }: { busy?: boolean; onLogin: (values: LoginValues) => void | Promise<void>; onInfo: (dialog: AuthDialog) => void }) {
  return <div className="login-content">
    <section className="product-panel" aria-labelledby="product-title">
      <span className="status-tag">업무 운영 플랫폼</span>
      <h1 id="product-title">복잡한 운영은 연결하고,<br />중요한 업무에 집중하세요.</h1>
      <p className="product-description">과정별 할 일부터 조직의 진행 현황, 리더 승인까지.<br />LION TIME의 모든 업무 흐름을 한곳에서 관리합니다.</p>
      <div className="workflow-preview" aria-label="업무 흐름 예시">
        <div className="workflow-heading"><strong>사업 1 · 운영 현황</strong><strong>78%</strong></div>
        <div className="progress-track" role="img" aria-label="예시 진행률 78%"><span /></div>
        <div className="workflow-step"><img src={check} alt="" width="20" height="20" /><span>담당자가 완료하고 메모를 제출합니다</span></div>
        <div className="workflow-step"><img src={shield} alt="" width="20" height="20" /><span>리더가 확인하고 승인을 확정합니다</span></div>
        <div className="workflow-step"><img src={chart} alt="" width="20" height="20" /><span>팀의 진행 현황이 실시간으로 연결됩니다</span></div>
      </div>
      <p className="product-caption">하나의 계정 · 역할에 맞는 업무 공간</p>
    </section>
    <section className="login-panel" aria-labelledby="login-title">
      <div className="welcome-copy"><p className="eyebrow">업무의 새로운 연결</p><h2 id="login-title">반갑습니다.</h2><p className="login-description">회사 Google 계정으로 로그인하고<br />나에게 배정된 업무를 확인하세요.</p><p className="login-description">(데모 버전에서는 이메일과 이름으로 로그인합니다.)</p></div>
      <Form layout="vertical" onFinish={onLogin} requiredMark={false} className="credentials-form" disabled={busy} size="middle">
        <Form.Item label="이름" name="name" rules={[{ required: true, whitespace: true, message: '이름을 입력해 주세요.' }]}><Input variant="underlined" allowClear autoComplete="name" placeholder="가입한 이름을 입력하세요" maxLength={200} /></Form.Item>
        <Form.Item label="이메일" name="email" rules={[{ required: true, type: 'email', message: '올바른 이메일을 입력해 주세요.' }]}><Input variant="underlined" allowClear autoComplete="username" type="email" placeholder="이메일을 입력하세요" maxLength={254} /></Form.Item>
        <Button type="primary" block htmlType="submit" loading={busy}>로그인</Button>
      </Form>
      <div className="security-note"><img src={shieldMuted} alt="" width="20" height="20" /><p>처음 로그인하면 소속 조직의 가입 승인이 필요합니다.</p></div>
      <p className="legal-copy">로그인 시 <button onClick={() => onInfo(info.terms)}>서비스 이용약관</button> 및 <button onClick={() => onInfo(info.privacy)}>개인정보 처리방침</button>에 동의한 것으로 간주합니다.</p>
    </section>
  </div>;
}
