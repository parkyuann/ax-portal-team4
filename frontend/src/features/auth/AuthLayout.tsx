import type { AuthUser, AuthDialog } from './types.ts';
import { Button } from 'antd';
export const info = {
  support: { title: '관리자에게 문의', body: '소속 조직의 관리자에게 가입 상태와 회사 계정 이메일을 알려주세요. 공식 문의처는 운영 담당자 확인 후 연결할 예정입니다.' },
  privacy: { title: '개인정보 처리방침', body: '개인정보 처리방침은 운영 담당자 확인 후 연결할 예정입니다.' },
  terms: { title: '서비스 이용약관', body: '서비스 이용약관은 운영 담당자 확인 후 연결할 예정입니다.' },
};
export function AuthLayout({ user, busy, onLogout, onInfo, children }: { user?: AuthUser; busy?: boolean; onLogout: () => void; onInfo: (dialog: AuthDialog) => void; children: React.ReactNode }) {
  return <div className="auth-shell">
    <a className="skip-link" href="#main-content">본문으로 바로가기</a>
    <header className="auth-header">
      <div className="brand-lockup"><span className="brand-name">LION TIME</span><span className="brand-tagline">Every task, right on time.</span></div>
      {user ? <div className="account-menu"><span>{user.name} · {user.email}</span><Button type="text" onClick={onLogout} loading={busy}>로그아웃</Button></div> : <Button type="text" className="help-link" onClick={() => onInfo(info.support)}>도움이 필요하신가요? <span aria-hidden="true">↗</span></Button>}
    </header>
    <main id="main-content" tabIndex={-1}>{children}</main>
    {!user && <footer className="auth-footer"><span>© LION TIME. 모든 권리 보유.</span><div><button onClick={() => onInfo(info.privacy)}>개인정보 처리방침</button><button onClick={() => onInfo(info.terms)}>서비스 이용약관</button></div></footer>}
  </div>;
}
