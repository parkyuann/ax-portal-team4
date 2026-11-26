import { expect, test, type Page } from '@playwright/test';
import { authFile, type Role } from '../accounts';

// 역할별 첫 화면이 열리고 대표 영역이 보이는지만 확인한다.
// 이름이 들어가는 인사 문구 대신 고정된 영역 제목을 쓴다.
// 관리자 홈의 영역 제목은 antd Card 제목이라 heading 역할이 없어 글자로 찾는다(textOnly).
const homes: { role: Role; label: string; heading: string; textOnly?: boolean }[] = [
  { role: 'admin', label: '관리자', heading: '운영 관리 바로가기', textOnly: true },
  { role: 'leader', label: '리더', heading: '검토 목록' },
  { role: 'assignee', label: '담당자', heading: '나의 제출 현황' },
  { role: 'viewer', label: '열람 전용', heading: '과정별 할 일' },
];

function collectPageErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  return errors;
}

for (const { role, label, heading, textOnly } of homes) {
  test.describe(`${label} 홈 @smoke`, () => {
    test.use({ storageState: authFile(role) });

    test(`${label} 홈이 열린다`, async ({ page }) => {
      const errors = collectPageErrors(page);
      await page.goto('workspace');

      await expect(page).toHaveURL(/\/workspace/);
      const region = textOnly ? page.getByText(heading, { exact: true }) : page.getByRole('heading', { name: heading });
      await expect(region).toBeVisible();
      await expect(page.getByRole('navigation')).toBeVisible();
      expect(errors, '화면 런타임 오류').toEqual([]);
    });
  });
}
