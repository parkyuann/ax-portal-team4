import { request, type FullConfig } from '@playwright/test';
import { accounts, authFile, roles } from './accounts';

// 사전 점검 + 역할별 API 로그인.
// 환경 문제로 모든 테스트가 실패하는 대신 원인 한 줄을 남기고 바로 멈춘다.
export default async function globalSetup(config: FullConfig) {
  const baseURL = config.projects[0].use.baseURL!;
  const fail = (reason: string): never => {
    throw new Error(`[E2E 사전 점검 실패] ${reason} (대상: ${baseURL})`);
  };

  for (const role of roles) {
    const api = await request.newContext({ baseURL });
    try {
      const configResponse = await api
        .get('api/auth/config')
        .catch(() => fail('프론트 서버에 연결할 수 없음. Docker Compose가 떠 있는지 확인'));
      if (!configResponse.ok()) fail(`GET /api/auth/config ${configResponse.status()}. 백엔드 상태 확인`);
      const { mode, csrfToken } = await configResponse.json();
      if (mode !== 'DEMO' || !csrfToken) fail(`인증 모드가 DEMO가 아님(mode=${mode})`);

      const login = await api.post('api/auth/login', { headers: { 'X-CSRF-Token': csrfToken }, data: accounts[role] });
      if (!login.ok()) fail(`${role}(${accounts[role].email}) 로그인 ${login.status()}. 시드 데이터 적재 여부 확인`);

      await api.storageState({ path: authFile(role) });
    } finally {
      await api.dispose();
    }
  }
}
