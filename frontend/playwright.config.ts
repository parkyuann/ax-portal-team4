import { defineConfig, devices } from '@playwright/test';

// E2E 대상 주소. 기본값은 로컬 Docker Compose 프론트(3000)이며 BASE_PATH를 쓰면 경로까지 넣는다.
// Vite 개발 서버(5173)는 .env 설정에 따라 원격 API를 프록시하므로 기본 대상으로 쓰지 않는다.
const baseURL = (process.env.E2E_BASE_URL || 'http://localhost:3000').replace(/\/?$/, '/');

export default defineConfig({
  testDir: './e2e/specs',
  outputDir: './e2e-results/artifacts',
  globalSetup: './e2e/global-setup.ts',
  // 상태를 바꾸는 시나리오가 같은 시드 데이터를 공유하므로 우선 직렬 실행한다.
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 30_000,
  expect: { timeout: 10_000 },
  forbidOnly: !!process.env.CI,
  reporter: [
    ['line'],
    ['json', { outputFile: 'e2e-results/results.json' }],
    ['html', { outputFolder: 'e2e-results/report', open: 'never' }],
  ],
  use: {
    baseURL,
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1920, height: 1080 } } }],
});
