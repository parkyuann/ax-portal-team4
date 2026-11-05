import type { Application, AuthContext, AuthDialog, LoginValues } from './types.ts';
import { useCallback, useEffect, useState } from 'react';
import { Alert, Button, ConfigProvider, Modal, Spin, theme } from 'antd';
import { AuthLayout } from './AuthLayout.tsx';
import { LoginPage } from './LoginPage.tsx';
import { ApprovalPage } from './ApprovalPage.tsx';
import { ApiError, authApi, getDestination, loginWithApplication, paths } from './authApi.ts';
import { previewContext } from './preview.ts';

export function AuthApp() {
  const preview = import.meta.env.DEV && new URLSearchParams(location.search).get('preview');
  const [context, setContext] = useState<AuthContext | null>(null);
  const [application, setApplication] = useState<Application | null>(null);
  const [loading, setLoading] = useState(() => location.pathname === paths.approval || Boolean(preview));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [dialog, setDialog] = useState<AuthDialog | null>(null);
  const [dark, setDark] = useState(() => matchMedia('(prefers-color-scheme: dark)').matches);

  useEffect(() => {
    const query = matchMedia('(prefers-color-scheme: dark)');
    const listener = (event: MediaQueryListEvent) => setDark(event.matches);
    query.addEventListener('change', listener);
    return () => query.removeEventListener('change', listener);
  }, []);

  const acceptContext = useCallback((next: AuthContext) => {
    getDestination(next);
    setContext(next);
    history.replaceState(null, '', paths.approval);
  }, []);

  const load = useCallback(async (signal?: AbortSignal) => {
    setError('');
    try {
      if (preview) {
        const sample = previewContext(preview);
        setContext(sample);
        setApplication(sample?.application ?? null);
        return true;
      }
      await authApi.config(signal);
      try {
        const next = await authApi.me(signal);
        getDestination(next);
        const details = ['PENDING', 'REJECTED'].includes(next.user.status) ? await authApi.application(signal) : null;
        if (signal?.aborted) return false;
        setApplication(details);
        acceptContext(next);
      }
      catch (err) {
        if (!(err instanceof ApiError) || err.status !== 401) throw err;
        setContext(null);
        setApplication(null);
        history.replaceState(null, '', paths.login);
      }
      return true;
    } catch (err) {
      if (!(err instanceof Error && err.name === 'AbortError')) setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
      return false;
    } finally { if (!signal?.aborted) setLoading(false); }
  }, [acceptContext, preview]);

  useEffect(() => {
    // 로그인 폼은 API 응답을 기다리지 않고 표시한다. 제거된 /signup도 로그인으로 연결한다.
    if (!preview && location.pathname !== paths.approval) {
      if (location.pathname !== paths.login) history.replaceState(null, '', paths.login);
      setLoading(false); return;
    }
    const controller = new AbortController();
    load(controller.signal);
    return () => controller.abort();
  }, [load]);

  async function refresh() {
    if (busy) return;
    setBusy(true);
    setNotice('');
    if (await load()) setNotice('가입 상태를 다시 확인했습니다.');
    setBusy(false);
  }
  async function logout() {
    if (preview) { location.assign(paths.login); return; }
    setBusy(true); setError('');
    try {
      await authApi.config();
      await authApi.logout();
      setContext(null);
      setApplication(null);
      history.replaceState(null, '', paths.login);
    } catch (err) { setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.'); }
    finally { setBusy(false); }
  }
  async function submitCredentials(values: LoginValues) {
    if (busy) return;
    if (preview) { setDialog({ title: '개발용 미리보기', body: '이 화면에서는 실제 DB 조회나 승인 요청을 전송하지 않습니다. 승인 상태 미리보기에서 각 상태를 확인할 수 있습니다.' }); return; }
    setBusy(true); setError('');
    try {
      const result = await loginWithApplication(values);
      setApplication(result.application);
      acceptContext(result.context);
    } catch (err) { setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.'); }
    finally { setBusy(false); }
  }
  return <ConfigProvider theme={{ algorithm: dark ? theme.darkAlgorithm : theme.defaultAlgorithm, token: {
    colorPrimary: '#ff6000', borderRadius: 6, fontFamily: '"Noto Sans KR", "Malgun Gothic", sans-serif',
    colorText: dark ? '#f3f4f6' : '#1c1c1c', controlHeight: 36,
  } }}>
    <AuthLayout user={context?.user} busy={busy} onLogout={logout} onInfo={setDialog}>
      {preview && <div className="preview-banner">개발용 화면 미리보기 · 실제 로그인 및 데이터 저장이 수행되지 않습니다.</div>}
      {error && <div className="page-feedback"><Alert title={error} type="error" showIcon /></div>}
      {loading ? <div className="loading-state" role="status"><Spin size="large" /><p>로그인 상태를 확인하고 있어요.</p></div> : context?.user ?
        <ApprovalPage key={context.user.status} context={context} application={application} preview={Boolean(preview)} busy={busy} onRefresh={refresh} onInfo={setDialog} notice={notice} onSessionExpired={() => { setContext(null); setApplication(null); history.replaceState(null, '', paths.login); setError('로그인이 만료되었습니다. 다시 로그인해 주세요.'); }} /> :
        <LoginPage busy={busy} onLogin={submitCredentials} onInfo={setDialog} />}
    </AuthLayout>
    <Modal title={dialog?.title} open={Boolean(dialog)} onCancel={() => setDialog(null)} footer={<Button onClick={() => setDialog(null)}>확인</Button>}><p>{dialog?.body}</p></Modal>
  </ConfigProvider>;
}
