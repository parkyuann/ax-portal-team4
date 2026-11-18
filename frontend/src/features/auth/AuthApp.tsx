import type { Application, AuthContext, AuthDialog, LoginValues } from './types.ts';
import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { Alert, Button, ConfigProvider, Modal, Select, Spin, theme } from 'antd';
import { AuthLayout } from './AuthLayout.tsx';
import { LoginPage } from './LoginPage.tsx';
import { ApprovalPage } from './ApprovalPage.tsx';
import { ApiError, authApi, getDestination, loginWithApplication, paths, activeRole, rolesForBusiness, clearCsrfToken, getAuthRedirect } from './authApi.ts';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import { previewContext } from './preview.ts';
import { ViewerWorkspacePage } from '../workspace/ViewerWorkspacePage.tsx';

const Workspace = lazy(() => import('../workspace/WorkspacePage.tsx'));

export function AuthApp() {
  const preview = import.meta.env.DEV && new URLSearchParams(location.search).get('preview');
  const [context, setContext] = useState<AuthContext | null>(null);
  const contextRef = useRef<AuthContext | null>(null);
  const [application, setApplication] = useState<Application | null>(null);
  const [loading, setLoading] = useState(true);
  const mutationLock = useRef(false);
  const loadVersion = useRef(0);
  const restoreController = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [restoreFailed, setRestoreFailed] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [dialog, setDialog] = useState<AuthDialog | null>(null);
  const { resolvedMode } = useDesignSystem();
  const dark = resolvedMode === 'dark';

  const acceptContext = useCallback((next: AuthContext) => {
    getDestination(next);
    contextRef.current = next;
    setContext(next);
    const target = getAuthRedirect(next, location.pathname);
    if (target) history.replaceState(null, '', target);
  }, []);

  const load = useCallback(async (parentSignal?: AbortSignal, background = false) => {
    restoreController.current?.abort();
    const controller = new AbortController();
    restoreController.current = controller;
    const signal = parentSignal ? AbortSignal.any([parentSignal, controller.signal]) : controller.signal;
    const version = ++loadVersion.current;
    setError(''); setRestoreFailed(false);
    try {
      if (preview) {
        const sample = previewContext(preview);
        contextRef.current = sample;
        setContext(sample);
        setApplication(sample?.application ?? null);
        return true;
      }
      await authApi.config(signal);
      try {
        const next = await authApi.me(signal);
        getDestination(next);
        const details = ['PENDING', 'REJECTED'].includes(next.user.status) ? await authApi.application(signal) : null;
        if (signal?.aborted || version !== loadVersion.current) return false;
        setApplication(details);
        acceptContext(next);
      }
      catch (err) {
        if (signal?.aborted || version !== loadVersion.current) return false;
        if (!(err instanceof ApiError) || err.status !== 401) throw err;
        contextRef.current = null; setContext(null);
        setApplication(null);
        history.replaceState(null, '', paths.login);
      }
      return true;
    } catch (err) {
      if (version === loadVersion.current && !(err instanceof Error && err.name === 'AbortError')) {
        // 백그라운드 통신 장애는 세션 만료가 아니다. 작성 중인 화면을 유지한다.
        if (!background || !contextRef.current) {
          contextRef.current = null; setContext(null); setApplication(null); setRestoreFailed(true);
        }
        setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
      }
      return false;
    } finally { if (!signal?.aborted && version === loadVersion.current) setLoading(false); }
  }, [acceptContext, preview]);

  useEffect(() => {
    const controller = new AbortController();
    load(controller.signal);
    const restore = () => { if (mutationLock.current) return; void load(controller.signal, true); };
    const focus = () => { if (!mutationLock.current) restore(); };
    window.addEventListener('popstate', restore);
    window.addEventListener('focus', focus);
    return () => { controller.abort(); window.removeEventListener('popstate', restore); window.removeEventListener('focus', focus); };
  }, [load]);

  async function refresh() {
    if (mutationLock.current) return;
    mutationLock.current = true;
    setBusy(true);
    setNotice('');
    if (await load()) setNotice('가입 상태를 다시 확인했습니다.');
    mutationLock.current = false;
    setBusy(false);
  }
  async function logout() {
    if (mutationLock.current) return;
    if (preview) { location.assign(paths.login); return; }
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true;
    setBusy(true); setError('');
    try {
      await authApi.config();
      await authApi.logout();
      clearCsrfToken();
      contextRef.current = null; setContext(null);
      setApplication(null);
      history.replaceState(null, '', paths.login);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) { clearCsrfToken(); contextRef.current = null; setContext(null); setApplication(null); history.replaceState(null, '', paths.login); }
      setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
    }
    finally { mutationLock.current = false; setBusy(false); }
  }
  async function submitCredentials(values: LoginValues) {
    if (mutationLock.current) return;
    if (preview) { setDialog({ title: '개발용 미리보기', body: '이 화면에서는 실제 DB 조회나 승인 요청을 전송하지 않습니다. 승인 상태 미리보기에서 각 상태를 확인할 수 있습니다.' }); return; }
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true;
    setBusy(true); setError('');
    try {
      const result = await loginWithApplication(values);
      setApplication(result.application);
      acceptContext(result.context);
    } catch (err) { setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.'); }
    finally { mutationLock.current = false; setBusy(false); }
  }
  async function changeContext(businessId: string, roleAssignmentId: string | null) {
    if (mutationLock.current) return;
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true; setBusy(true); setError('');
    try {
      await authApi.config();
      acceptContext(await authApi.context({ businessId, roleAssignmentId }));
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearCsrfToken(); contextRef.current = null; setContext(null); setApplication(null); history.replaceState(null, '', paths.login);
      }
      if (err instanceof ApiError && err.status === 403) await load();
      setError(err instanceof Error ? err.message : '전환하지 못했습니다.');
    } finally { mutationLock.current = false; setBusy(false); }
  }
  if (!loading && context?.user.status === 'ACTIVE' && activeRole(context) && !preview) {
    return <>{(error || activeRole(context)?.role !== 'LEADER') && <Alert title={error || '업무 데이터는 예시 데이터입니다.'} type={error ? 'error' : 'info'} showIcon action={error ? <Button onClick={() => void load(undefined, true)}>다시 시도</Button> : undefined} />}
      {activeRole(context)?.role === 'VIEWER' ? <ViewerWorkspacePage key={`${context.activeBusinessId}:${context.activeRoleAssignmentId}`} context={context} busy={busy} onContextChange={changeContext} onLogout={logout} /> : <Suspense fallback={<Spin />}><Workspace key={`${context.activeBusinessId}:${context.activeRoleAssignmentId}`} session={context} busy={busy} onContextChange={changeContext} onLogout={logout} /></Suspense>}</>;
  }
  return <ConfigProvider theme={{ algorithm: dark ? theme.darkAlgorithm : theme.defaultAlgorithm, token: {
    colorPrimary: '#ff6000', borderRadius: 6, fontFamily: 'Pretendard, "Noto Sans KR", "Malgun Gothic", sans-serif',
    colorText: dark ? '#f9f9f9' : '#1c1c1c', controlHeight: 36,
    ...(dark ? { colorBgContainer: '#24272f', colorBgElevated: '#24272f', colorTextSecondary: '#adb2bc', colorBorder: '#3a3f4b' } : {}),
  } }}>
    <AuthLayout user={context?.user} busy={busy} onLogout={logout} onInfo={setDialog}>
      {preview && <div className="bg-[var(--auth-tag-bg)] px-6 py-2 text-center text-xs text-[var(--auth-tag-text)] min-[801px]:py-1">개발용 화면 미리보기 · 실제 로그인 및 데이터 저장이 수행되지 않습니다.</div>}
      {error && (loading || restoreFailed || Boolean(context?.user)) && <div className="pointer-events-none fixed inset-x-4 top-4 z-50 flex justify-center"><Alert className="pointer-events-auto w-full max-w-[620px] shadow-lg" title={error} type="error" showIcon closable onClose={() => setError('')} /></div>}
      {!loading && context?.user.status === 'ACTIVE' && !activeRole(context) && <div className="p-6">
        <p>현재 사업에 배정된 역할이 없습니다. 다른 사업을 선택하거나 관리자에게 문의해 주세요.</p>
        <Select aria-label="사업 선택" value={context.activeBusinessId ?? undefined} disabled={busy} options={context.availableBusinesses?.map(b => ({ value: b.id, label: b.name }))} onChange={id => changeContext(id, rolesForBusiness(context, id)[0]?.id ?? null)} />
      </div>}
      {restoreFailed ? <Button onClick={() => { setLoading(true); void load(); }}>연결 다시 시도</Button> : loading ? <div className="flex min-h-[70vh] flex-col items-center justify-center gap-5 text-[var(--auth-muted)]" role="status"><Spin size="large" /><p>로그인 상태를 확인하고 있어요.</p></div> : context?.user ?
        <ApprovalPage dark={dark} key={context.user.status} context={context} application={application} preview={Boolean(preview)} busy={busy} onRefresh={refresh} onInfo={setDialog} notice={notice} onBack={logout} onSessionExpired={() => { contextRef.current = null; setContext(null); setApplication(null); history.replaceState(null, '', paths.login); setError('로그인이 만료되었습니다. 다시 로그인해 주세요.'); }} /> :
        <LoginPage busy={busy} onLogin={submitCredentials} onInfo={setDialog} error={error} onDismissError={() => setError('')} />}
    </AuthLayout>
    <Modal title={dialog?.title} open={Boolean(dialog)} onCancel={() => setDialog(null)} footer={<Button onClick={() => setDialog(null)}>확인</Button>}><p>{dialog?.body}</p></Modal>
  </ConfigProvider>;
}
