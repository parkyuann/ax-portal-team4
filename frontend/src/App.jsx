import { lazy, Suspense } from 'react';
import { AuthApp } from './features/auth/AuthApp.jsx';
import { FeedbackState } from './shared/design-system/index.js';

const previews = import.meta.env.DEV ? {
  workspace: lazy(() => import('./dev/WorkspacePreview.jsx')),
  'design-system': lazy(() => import('./dev/DesignSystemPreview.jsx')),
} : null;

export default function App() {
  if (previews) {
    const base = import.meta.env.BASE_URL;
    const pathname = location.pathname;
    const route = pathname.startsWith(base) ? pathname.slice(base.length).replace(/\/$/, '') : '';
    if (Object.hasOwn(previews, route)) {
      const Preview = previews[route];
      return <Suspense fallback={<FeedbackState state="loading" />}><Preview /></Suspense>;
    }
  }

  return <AuthApp />;
}
