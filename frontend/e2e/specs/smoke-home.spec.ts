import { expect, test, type Page } from '@playwright/test';
import { authFile, type Role } from '../accounts';

// 역할별 첫 화면이 열리고 대표 영역이 보이는지만 확인한다.
// 이름이 들어가는 인사 문구 대신 고정된 영역 제목을 쓴다.
const homes: { role: Role; label: string; heading: string }[] = [
  { role: 'admin', label: '관리자', heading: '운영 관리 바로가기' },
  { role: 'leader', label: '리더', heading: '검토 목록' },
  { role: 'assignee', label: '담당자', heading: '나의 제출 현황' },
  { role: 'viewer', label: '열람 전용', heading: '과정별 할 일' },
];

function collectPageErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  return errors;
}

for (const { role, label, heading } of homes) {
  test.describe(`${label} 홈 @smoke`, () => {
    test.use({ storageState: authFile(role) });

    test(`${label} 홈이 열린다`, async ({ page }) => {
      const errors = collectPageErrors(page);
      await page.goto('workspace');

      await expect(page).toHaveURL(/\/workspace/);
      await expect(page.getByRole('heading', { name: heading })).toBeVisible();
      await expect(page.getByRole('navigation')).toBeVisible();
      expect(errors, '화면 런타임 오류').toEqual([]);
    });
  });
}
