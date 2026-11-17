import { lazy, Suspense } from 'react';
import { AuthApp } from './features/auth/AuthApp.tsx';
import { FeedbackState } from './shared/design-system/index.ts';

const previews = import.meta.env.DEV ? {
  'workspace-preview': lazy(() => import('./dev/WorkspacePreview.tsx')),
  'design-system': lazy(() => import('./dev/DesignSystemPreview.tsx')),
} : null;

export default function App() {
  if (previews) {
    const base = import.meta.env.BASE_URL;
    const pathname = location.pathname;
    const route = pathname.startsWith(base) ? pathname.slice(base.length).replace(/\/$/, '') : '';
    if (Object.hasOwn(previews, route)) {
      const Preview = previews[route as keyof typeof previews];
      return <Suspense fallback={<FeedbackState state="loading" />}><Preview /></Suspense>;
    }
  }

  return <AuthApp />;
}
