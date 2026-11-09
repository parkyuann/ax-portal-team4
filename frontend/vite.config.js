import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '..', 'BASE_PATH');
  const base = `/${(env.BASE_PATH || '').replace(/^\/+|\/+$/g, '')}`.replace(/\/$/, '');
  return {
    base: `${base}/`,
    plugins: [react(), tailwindcss()],
    server: { proxy: { [`${base}/api`]: { target: 'http://127.0.0.1:8080', changeOrigin: true } } },
  };
});
