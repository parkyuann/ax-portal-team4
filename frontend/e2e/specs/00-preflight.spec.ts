import { expect, test } from '@playwright/test';
import { accounts, authFile, roles } from '../accounts';

// 저장한 로그인 상태가 실제 세션으로 동작하는지 API로만 확인한다.
test.describe('사전 점검 @smoke @p0', () => {
  for (const role of roles) {
    test.describe(role, () => {
      test.use({ storageState: authFile(role) });

      test(`${role} 세션으로 내 정보 조회`, async ({ request }) => {
        const response = await request.get('api/me');
        expect(response.status()).toBe(200);
        const me = await response.json();
        expect(me.user.email).toBe(accounts[role].email);
        expect(me.user.status).toBe('ACTIVE');
      });
    });
  }
});
