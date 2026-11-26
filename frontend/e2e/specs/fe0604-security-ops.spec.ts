import { expect, request, test } from '@playwright/test';
import { accounts, authFile } from '../accounts';
import { baseURL, json, login, runId, seed, type Session } from '../helpers/api';

// 공식 명세 §3 통합 시연 8·11·12와 WBS FE06.04(우회 거부·세션 만료·문서 인증·설정 왕복).
let admin: Session;
let assignee: Session;
let otherLeader: Session;
test.beforeAll(async () => {
  admin = await login(accounts.admin);
  assignee = await login(accounts.assignee);
  otherLeader = await login(accounts.otherLeader);
});
test.afterAll(async () => {
  await Promise.all([admin, assignee, otherLeader].map((s) => s?.dispose()));
});

// ORG1 소속 시드 과정 (seed/dev-seed.sql)
const org1CourseId = '3';

test.describe('시연 8 서비스 토큰 @fe0604 @p0', () => {
  test('발급한 토큰으로 요약 API 200 → 폐기 후 같은 호출 401', async () => {
    const course = await json(await admin.get(`api/courses/${org1CourseId}`), 200, '과정 조회');
    const issued = await json(
      await admin.send('POST', 'api/admin/api-clients', {
        name: `E2E 토큰 ${runId}`,
        scope: 'READ',
        businessIds: [seed.business.id],
      }),
      201,
      '토큰 발급',
    );
    expect(issued.token).toMatch(/^axp_/);

    const external = await request.newContext({
      baseURL,
      extraHTTPHeaders: { Authorization: `Bearer ${issued.token}` },
    });
    const path = `api/integration/courses/${encodeURIComponent(course.externalKey)}/summary?businessId=${seed.business.id}`;
    const summary = await json(await external.get(path), 200, '요약 API');
    expect(summary.externalKey).toBe(course.externalKey);
    expect(summary).toHaveProperty('total');
    expect(JSON.stringify(summary), '이름·메모 제외').not.toContain('@example.com');

    // 서비스 토큰으로 일반 API는 막힌다.
    expect((await external.get('api/me')).status()).toBe(401);

    await json(await admin.send('DELETE', `api/admin/api-clients/${issued.client.id}`), 204, '토큰 폐기');
    const revoked = await external.get(path);
    expect(revoked.status()).toBe(401);
    expect((await revoked.json()).error.code).toBe('TOKEN_REVOKED');
    await external.dispose();
  });
});

test.describe('시연 12 다른 조직 리더 차단 @fe0604 @p0', () => {
  test('ORG2 리더는 ORG1 과정을 API·주소 직접 입력으로 볼 수 없다', async ({ browser }) => {
    const course = await json(await admin.get(`api/courses/${org1CourseId}`), 200, '과정 조회');
    const direct = await otherLeader.get(`api/courses/${org1CourseId}`);
    expect([403, 404], `ORG2 리더 과정 조회 ${direct.status()}`).toContain(direct.status());
    const tasks = await otherLeader.get(`api/courses/${org1CourseId}/tasks`);
    expect([403, 404]).toContain(tasks.status());

    const context = await browser.newContext();
    await context.addCookies((await otherLeader.api.storageState()).cookies);
    const page = await context.newPage();
    await page.goto(`workspace?view=review&courseId=${org1CourseId}`);
    await expect(page.getByRole('heading', { name: '담당자 업무 관리' })).toBeVisible();
    await expect(page.getByRole('cell', { name: new RegExp(course.name) })).toHaveCount(0);
    await context.close();
  });
});

test.describe('세션·문서 인증 @fe0604 @p0', () => {
  test('세션 쿠키가 사라지면 업무 화면에서 로그인 화면으로 돌아간다', async ({ browser }) => {
    const context = await browser.newContext({ storageState: authFile('assignee') });
    const page = await context.newPage();
    await page.goto('workspace');
    await expect(page.getByRole('heading', { name: '나의 제출 현황' })).toBeVisible();
    await context.clearCookies();
    await page.reload();
    await expect(page).toHaveURL(/\/login/);
    await expect(page.getByRole('button', { name: '로그인' })).toBeVisible();
    await context.close();
  });

  test('로그인하지 않은 요청은 문서 PDF와 업무 API를 받을 수 없다', async () => {
    const anonymous = await request.newContext({ baseURL });
    const documents = await json(
      await assignee.get(`api/documents?businessId=${seed.business.id}&size=50`),
      200,
      '문서 목록',
    );
    const file = documents.items.find((d: any) => d.type === 'FILE' || d.hasFile || d.fileName) ?? documents.items[0];
    expect(file, '문서').toBeTruthy();
    for (const path of [
      `api/documents/${file.id}/file`,
      `api/documents/${file.id}`,
      'api/tasks/my?businessId=1',
      `api/courses/${org1CourseId}`,
    ]) {
      const response = await anonymous.get(path);
      expect(response.status(), path).toBe(401);
    }
    await anonymous.dispose();
  });
});

test.describe('시연 11 물어보기 @fe0604 @needs-nlp', () => {
  test('질문하면 Q&A 답변·후보(최대 3개)·문서 구절(문서명·쪽) 중 하나로 답한다', async () => {
    const response = await assignee.send('POST', 'api/ask', {
      businessId: seed.business.id,
      question: '과정 운영 중 출석 확인은 어떻게 하나요?',
    });
    test.skip([502, 503].includes(response.status()), `NLP 서비스 응답 없음(${response.status()})`);
    const result = await json(response, 200, '물어보기');
    expect(['ANSWER', 'CANDIDATES', 'DOCUMENTS', 'SCREEN', 'NO_ANSWER']).toContain(result.resultType);
    expect(result.candidates.length).toBeLessThanOrEqual(3);
    if (result.resultType === 'ANSWER') expect(result.answer.text).toBeTruthy();
    for (const citation of result.citations) {
      expect(citation.title).toBeTruthy();
      expect(citation.page).toBeGreaterThanOrEqual(1);
    }
  });

  test('개인정보가 들어간 질문은 422로 막힌다', async () => {
    const response = await assignee.send('POST', 'api/ask', {
      businessId: seed.business.id,
      question: '010-1234-5678 번호로 연락해도 되나요?',
    });
    expect(response.status()).toBe(422);
    expect((await response.json()).error.code).toBe('PERSONAL_DATA_DETECTED');
  });
});

test.describe('설정 내보내기·가져오기 왕복 @fe0604', () => {
  test('내보낸 템플릿 파일을 그대로 가져오면 미리보기에 변경·오류가 없다', async () => {
    const exported = await admin.get(`api/admin/export?kind=templates&businessId=${seed.business.id}`);
    expect(exported.status()).toBe(200);
    const body = await exported.body();
    const job = await json(
      await admin.send('POST', 'api/admin/import?dryRun=true&kind=templates', undefined, {
        multipart: { file: { name: 'templates-e2e.json', mimeType: 'application/json', buffer: body } },
      }),
      201,
      '설정 가져오기 미리보기',
    );
    expect(job.status).toBe('PREVIEW');
    expect(job.counts).toMatchObject({ added: 0, changed: 0, error: 0 });
    expect(job.counts.unchanged).toBeGreaterThan(0);
    await json(await admin.send('POST', `api/admin/imports/${job.id}/cancel`, {}), 200, '미리보기 취소');
  });
});
