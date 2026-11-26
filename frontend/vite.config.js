import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

export default defineConfig(async ({ mode }) => {
  const env = loadEnv(mode, '..', ['BASE_PATH', 'DEV_API_']);
  const base = `/${(env.BASE_PATH || '').replace(/^\/+|\/+$/g, '')}`.replace(/\/$/, '');
  const target = env.DEV_API_TARGET || 'http://127.0.0.1:8080';
  const username = env.DEV_API_BASIC_USERNAME;
  const password = env.DEV_API_BASIC_PASSWORD;
  if (Boolean(username) !== Boolean(password))
    throw new Error('DEV_API_BASIC_USERNAME and DEV_API_BASIC_PASSWORD must both be set.');
  const authorization =
    username && password ? 'Basic ' + Buffer.from(username + ':' + password).toString('base64') : undefined;
  const plugins = [react(), tailwindcss()];
  // 번들 분석은 `npm run analyze`(mode=analyze)에서만 켠다. 운영 빌드는 플러그인을 불러오지도 않는다.
  if (mode === 'analyze') {
    const { visualizer } = await import('rollup-plugin-visualizer');
    plugins.push(
      visualizer({ filename: 'bundle-analysis/stats.html', template: 'treemap', gzipSize: true }),
      visualizer({ filename: 'bundle-analysis/stats.json', template: 'raw-data', gzipSize: true }),
    );
  }
  return {
    base: `${base}/`,
    plugins,
    server: {
      proxy: {
        [`${base}/api`]: {
          target,
          changeOrigin: true,
          headers: { ...(authorization ? { Authorization: authorization } : {}), 'ngrok-skip-browser-warning': 'true' },
          cookieDomainRewrite: '',
          configure(proxy) {
            // 원격 HTTPS 세션 쿠키를 로컬 HTTP 개발 서버에서도 사용한다.
            proxy.on('proxyRes', (response) => {
              if (response.headers['set-cookie'])
                response.headers['set-cookie'] = response.headers['set-cookie'].map((cookie) =>
                  cookie.replace(/;\s*Secure\b/gi, ''),
                );
            });
          },
        },
      },
    },
  };
});
