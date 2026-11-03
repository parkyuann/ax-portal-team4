import { lazy, Suspense } from 'react';
import { FeedbackState } from './shared/design-system/index.js';

const DesignSystemPreview = import.meta.env.DEV ? lazy(() => import('./dev/DesignSystemPreview.jsx')) : null;
const WorkspacePreview = import.meta.env.DEV ? lazy(() => import('./dev/WorkspacePreview.jsx')) : null;

export default function App() {
  const pathname = location.pathname.replace(/\/$/, '');

  if (WorkspacePreview && pathname.endsWith('/workspace')) {
    return <Suspense fallback={<FeedbackState state="loading" />}><WorkspacePreview /></Suspense>;
  }

  if (DesignSystemPreview && pathname.endsWith('/design-system')) {
    return <Suspense fallback={<FeedbackState state="loading" />}><DesignSystemPreview /></Suspense>;
  }

  return null;
}
