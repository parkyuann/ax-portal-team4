import React from 'react';
import ReactDOM from 'react-dom/client';
import { DesignSystemProvider } from './shared/design-system/index.ts';
import App from './App.tsx';
import './styles.css';
import { markMockAuditReady, mockAuditRequested } from './mocks/config.ts';

const root = document.getElementById('root');
if (!root) throw new Error('React 루트 요소를 찾을 수 없습니다.');

if (import.meta.env.DEV && mockAuditRequested) {
  try {
    const { startMocks } = await import('./mocks/browser.ts');
    await startMocks();
    markMockAuditReady();
  } catch (error) {
    console.error('감사 로그 MSW를 시작하지 못했습니다.', error);
  }
}

ReactDOM.createRoot(root).render(
  <React.StrictMode>
    <DesignSystemProvider><App /></DesignSystemProvider>
  </React.StrictMode>,
);
