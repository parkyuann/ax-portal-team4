import type { Application, AuthContext, AuthDialog, LoginValues } from './types.ts';
import { Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { Alert, Button, ConfigProvider, Modal, Spin, theme } from 'antd';
import { AuthLayout } from './AuthLayout.tsx';
import { LoginPage } from './LoginPage.tsx';
import { ApprovalPage } from './ApprovalPage.tsx';
import {
  authApi,
  getDestination,
  loginWithApplication,
  paths,
  activeRole,
  getAuthRedirect,
  shouldRecheckSession,
  shouldShowSessionExpired,
} from './authApi.ts';
import { useDesignSystem } from '../../shared/design-system/DesignSystemProvider.tsx';
import { foundations } from '../../shared/design-system/tokens.ts';
import { ErrorPage, type PageFailure } from '../errors/ErrorPage.tsx';
import { ApiError, clearCsrfToken, hasCsrfToken } from '../../shared/api/http.ts';
import { lazyNamed, preload, ScreenErrorBoundary, ScreenLoading } from '../../shared/lazy/lazyScreen.tsx';
import { loadViewerWorkspace, loadWorkspacePage, preloadWorkspace } from '../workspace/workspaceLoaders.ts';

// 로그인 화면에는 워크스페이스 코드를 넣지 않는다. 로그인·세션 확인 뒤 역할 화면을 받는다.
const Workspace = lazyNamed(loadWorkspacePage, 'default');
const ViewerWorkspacePage = lazyNamed(loadViewerWorkspace, 'ViewerWorkspacePage');
const UnassignedBusinessSelect = lazyNamed(() => import('./UnassignedBusinessSelect.tsx'), 'UnassignedBusinessSelect');

export function AuthApp() {
  const [context, setContext] = useState<AuthContext | null>(null);
  const contextRef = useRef<AuthContext | null>(null);
  const [application, setApplication] = useState<Application | null>(null);
  const [loading, setLoading] = useState(true);
  const mutationLock = useRef(false);
  const loadVersion = useRef(0);
  const restoreController = useRef<AbortController | null>(null);
  const lastCheckedAt = useRef(0);
  const [busy, setBusy] = useState(false);
  const [restoreFailed, setRestoreFailed] = useState(false);
  const [pageFailure, setPageFailure] = useState<PageFailure | null>(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [dialog, setDialog] = useState<AuthDialog | null>(null);
  const { resolvedMode } = useDesignSystem();
  const dark = resolvedMode === 'dark';

  const expireSession = useCallback(() => {
    clearCsrfToken();
    contextRef.current = null;
    setContext(null);
    setApplication(null);
    setPageFailure({ status: 401, occurredAt: new Date() });
  }, []);

  const acceptContext = useCallback((next: AuthContext) => {
    getDestination(next);
    if (next.user.status === 'ACTIVE') preloadWorkspace(activeRole(next)?.role);
    contextRef.current = next;
    setContext(next);
    const target = getAuthRedirect(next, location.pathname);
    if (target) history.replaceState(null, '', target);
  }, []);

  const load = useCallback(
    async (parentSignal?: AbortSignal, background = false) => {
      restoreController.current?.abort();
      const controller = new AbortController();
      restoreController.current = controller;
      const signal = parentSignal ? AbortSignal.any([parentSignal, controller.signal]) : controller.signal;
      const version = ++loadVersion.current;
      lastCheckedAt.current = Date.now();
      setError('');
      setRestoreFailed(false);
      try {
        // 백그라운드 재확인은 이미 받은 CSRF 토큰을 그대로 쓴다. 만료되면 변경 요청 때 공통 request가 다시 받는다.
        if (!background || !hasCsrfToken()) await authApi.config(signal);
        try {
          const next = await authApi.me(signal);
          getDestination(next);
          const details = ['PENDING', 'REJECTED'].includes(next.user.status) ? await authApi.application(signal) : null;
          if (signal?.aborted || version !== loadVersion.current) return false;
          setApplication(details);
          acceptContext(next);
        } catch (err) {
          if (signal?.aborted || version !== loadVersion.current) return false;
          if (!(err instanceof ApiError) || err.status !== 401) throw err;
          if (shouldShowSessionExpired(Boolean(contextRef.current), err.code, location.pathname)) {
            expireSession();
            return false;
          }
          contextRef.current = null;
          setContext(null);
          setApplication(null);
          history.replaceState(null, '', paths.login);
        }
        return true;
      } catch (err) {
        if (version === loadVersion.current && !(err instanceof Error && err.name === 'AbortError')) {
          // 백그라운드 통신 장애는 세션 만료가 아니다. 작성 중인 화면을 유지한다.
          if (!background || !contextRef.current) {
            contextRef.current = null;
            setContext(null);
            setApplication(null);
            setRestoreFailed(true);
            if (err instanceof ApiError && (err.status === 403 || err.status === 500)) {
              setPageFailure({ status: err.status, occurredAt: new Date(), requestId: err.requestId });
            }
          }
          setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
        }
        return false;
      } finally {
        if (!signal?.aborted && version === loadVersion.current) setLoading(false);
      }
    },
    [acceptContext, expireSession],
  );

  useEffect(() => {
    if (pageFailure) return;
    const controller = new AbortController();
    load(controller.signal);
    const restore = () => {
      if (mutationLock.current) return;
      void load(controller.signal, true);
    };
    const focus = () => {
      if (!mutationLock.current && shouldRecheckSession(lastCheckedAt.current)) restore();
    };
    window.addEventListener('popstate', restore);
    window.addEventListener('focus', focus);
    return () => {
      controller.abort();
      window.removeEventListener('popstate', restore);
      window.removeEventListener('focus', focus);
    };
  }, [load, pageFailure]);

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
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true;
    setBusy(true);
    setError('');
    try {
      await authApi.logout();
      clearCsrfToken();
      contextRef.current = null;
      setContext(null);
      setApplication(null);
      history.replaceState(null, '', paths.login);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearCsrfToken();
        contextRef.current = null;
        setContext(null);
        setApplication(null);
        history.replaceState(null, '', paths.login);
      }
      setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
    } finally {
      mutationLock.current = false;
      setBusy(false);
    }
  }
  async function submitCredentials(values: LoginValues) {
    if (mutationLock.current) return;
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true;
    setBusy(true);
    setError('');
    try {
      // 로그인 응답을 기다리는 동안 공통 워크스페이스 화면을 함께 받는다.
      preload(loadWorkspacePage);
      const result = await loginWithApplication(values);
      setApplication(result.application);
      acceptContext(result.context);
    } catch (err) {
      setError(err instanceof Error ? err.message : '요청을 처리하지 못했습니다.');
    } finally {
      mutationLock.current = false;
      setBusy(false);
    }
  }
  async function changeContext(businessId: string, roleAssignmentId: string | null) {
    if (mutationLock.current) return;
    restoreController.current?.abort();
    ++loadVersion.current;
    mutationLock.current = true;
    setBusy(true);
    setError('');
    try {
      acceptContext(await authApi.context({ businessId, roleAssignmentId }));
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        expireSession();
        return;
      }
      if (err instanceof ApiError && err.status === 403) {
        if (await load()) setError('선택한 사업 또는 역할로 전환할 수 없어 현재 권한을 다시 확인했습니다.');
        return;
      }
      setError(err instanceof Error ? err.message : '전환하지 못했습니다.');
    } finally {
      mutationLock.current = false;
      setBusy(false);
    }
  }
  if (pageFailure) return <ErrorPage {...pageFailure} />;
  if (!loading && context?.user.status === 'ACTIVE' && activeRole(context)) {
    return (
      <>
        {error && (
          <Alert
            title={error}
            type="error"
            showIcon
            action={<Button onClick={() => void load(undefined, true)}>다시 시도</Button>}
          />
        )}
        <ScreenErrorBoundary fullPage>
          <Suspense fallback={<ScreenLoading fullPage />}>
            {activeRole(context)?.role === 'VIEWER' ? (
              <ViewerWorkspacePage
                key={`${context.activeBusinessId}:${context.activeRoleAssignmentId}`}
                context={context}
                busy={busy}
                onContextChange={changeContext}
                onLogout={logout}
              />
            ) : (
              <Workspace
                key={`${context.activeBusinessId}:${context.activeRoleAssignmentId}`}
                session={context}
                busy={busy}
                onContextChange={changeContext}
                onLogout={logout}
              />
            )}
          </Suspense>
        </ScreenErrorBoundary>
      </>
    );
  }
  return (
    <ConfigProvider
      theme={{
        algorithm: dark ? theme.darkAlgorithm : theme.defaultAlgorithm,
        token: {
          colorPrimary: foundations.brand.orange,
          borderRadius: 6,
          fontFamily: 'Pretendard, "Noto Sans KR", "Malgun Gothic", sans-serif',
          colorText: dark ? '#f9f9f9' : '#1c1c1c',
          controlHeight: 36,
          ...(dark
            ? {
                colorBgContainer: '#24272f',
                colorBgElevated: '#24272f',
                colorTextSecondary: '#adb2bc',
                colorBorder: '#3a3f4b',
              }
            : {}),
        },
      }}
    >
      <AuthLayout user={context?.user} busy={busy} onLogout={logout} onInfo={setDialog}>
        {error && (loading || restoreFailed || Boolean(context?.user)) && (
          <div className="pointer-events-none fixed inset-x-4 top-4 z-50 flex justify-center">
            <Alert
              className="pointer-events-auto w-full max-w-[620px] shadow-lg"
              title={error}
              type="error"
              showIcon
              closable
              onClose={() => setError('')}
            />
          </div>
        )}
        {!loading && context?.user.status === 'ACTIVE' && !activeRole(context) && (
          <div className="p-6">
            <p>현재 사업에 배정된 역할이 없습니다. 다른 사업을 선택하거나 관리자에게 문의해 주세요.</p>
            <Suspense fallback={null}>
              <UnassignedBusinessSelect context={context} busy={busy} onContextChange={changeContext} />
            </Suspense>
          </div>
        )}
        {restoreFailed ? (
          <Button
            onClick={() => {
              setLoading(true);
              void load();
            }}
          >
            연결 다시 시도
          </Button>
        ) : loading ? (
          <div
            className="flex min-h-[70vh] flex-col items-center justify-center gap-5 text-[var(--auth-muted)]"
            role="status"
          >
            <Spin size="large" />
            <p>로그인 상태를 확인하고 있어요.</p>
          </div>
        ) : context?.user ? (
          <ApprovalPage
            dark={dark}
            key={context.user.status}
            context={context}
            application={application}
            busy={busy}
            onRefresh={refresh}
            onInfo={setDialog}
            notice={notice}
            onBack={logout}
            onSessionExpired={expireSession}
          />
        ) : (
          <LoginPage
            busy={busy}
            onLogin={submitCredentials}
            onInfo={setDialog}
            error={error}
            onDismissError={() => setError('')}
          />
        )}
      </AuthLayout>
      <Modal
        title={dialog?.title}
        open={Boolean(dialog)}
        onCancel={() => setDialog(null)}
        footer={<Button onClick={() => setDialog(null)}>확인</Button>}
      >
        <p>{dialog?.body}</p>
      </Modal>
    </ConfigProvider>
  );
}
