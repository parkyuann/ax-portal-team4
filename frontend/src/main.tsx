import React from 'react';
import ReactDOM from 'react-dom/client';
import { DesignSystemProvider } from './shared/design-system/index.ts';
import App from './App.tsx';
import './styles.css';
import { markMockAuditReady, mockAuditRequested, mockAssigneeBusinessId, markMockAssigneeReady } from './mocks/config.ts';

const root = document.getElementById('root');
if (!root) throw new Error('React 루트 요소를 찾을 수 없습니다.');

if (import.meta.env.DEV && (mockAuditRequested || mockAssigneeBusinessId)) {
  try {
    const { startMocks } = await import('./mocks/browser.ts');
    await startMocks();
    if (mockAuditRequested) markMockAuditReady();
    if (mockAssigneeBusinessId) markMockAssigneeReady();
  } catch (error) {
    console.error('개발 MSW를 시작하지 못했습니다.', error);
  }
}

ReactDOM.createRoot(root).render(
  <React.StrictMode>
    <DesignSystemProvider><App /></DesignSystemProvider>
  </React.StrictMode>,
);
