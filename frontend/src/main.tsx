import React from 'react';
import ReactDOM from 'react-dom/client';
import { DesignSystemProvider } from './shared/design-system/DesignSystemProvider.tsx';
import { foundations } from './shared/design-system/tokens.ts';
import App from './App.tsx';
import './styles.css';

document.querySelector<HTMLMetaElement>('meta[name="theme-color"]')?.setAttribute('content', foundations.brand.orange);

const root = document.getElementById('root');
if (!root) throw new Error('React 루트 요소를 찾을 수 없습니다.');

ReactDOM.createRoot(root).render(
  <React.StrictMode>
    <DesignSystemProvider>
      <App />
    </DesignSystemProvider>
  </React.StrictMode>,
);
