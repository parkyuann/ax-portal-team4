import React from 'react';
import ReactDOM from 'react-dom/client';
import { DesignSystemProvider } from './shared/design-system/index.js';
import App from './App.jsx';
import './styles.css';

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <DesignSystemProvider><App /></DesignSystemProvider>
  </React.StrictMode>,
);
