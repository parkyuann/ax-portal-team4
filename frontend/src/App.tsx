import { AuthApp } from './features/auth/AuthApp.tsx';
import { paths } from './features/auth/authApi.ts';
import { ErrorPage } from './features/errors/ErrorPage.tsx';

export default function App() {
  const pathname = location.pathname.replace(/\/$/, '');
  const base = import.meta.env.BASE_URL.replace(/\/$/, '');
  if (import.meta.env.DEV && pathname === `${base}/error-preview`) {
    const code = new URLSearchParams(location.search).get('status');
    const status = Number(code);
    if (status === 401 || status === 403 || status === 404 || status === 500) {
      return <ErrorPage status={status} occurredAt={new Date()} />;
    }
  }
  if (![base, paths.login, paths.approval, paths.workspace].includes(pathname)) {
    return <ErrorPage status={404} occurredAt={new Date()} />;
  }
  return <AuthApp />;
}
