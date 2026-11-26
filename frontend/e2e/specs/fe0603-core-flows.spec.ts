import { expect, test } from '@playwright/test';
import { accounts, authFile } from '../accounts';
import { addDays, courseTasks, createCourse, json, login, runId, seed, todayKst, type Session } from '../helpers/api';

// 공식 명세 §3 통합 시연 1~7(웹 대체). 안드로이드 앱(시연 4 원문)은 팀 범위에서 제외해 웹 완료로 대체한다.
test.describe.configure({ mode: 'default' });

let admin: Session;
let leader: Session;
let assignee: Session;
test.beforeAll(async () => {
  admin = await login(accounts.admin);
  leader = await login(accounts.leader);
  assignee = await login(accounts.assignee);
});
test.afterAll(async () => {
  await Promise.all([admin, leader, assignee].map((s) => s?.dispose()));
});

test.describe('시연 1 가입 승인 @fe0603 @p0', () => {
  const pending = { email: 'new01@example.com', name: '서이든' };

  test('승인 대기 계정은 승인 대기 화면 → 리더 승인 후 업무 홈으로 들어간다', async ({ browser }) => {
    const before = await json(await admin.get(`api/users/${seed.user.new01}`), 200, 'new01 조회');
    test.skip(before.status !== 'PENDING', `new01이 이미 ${before.status} 상태라 재실행 불가(로컬 DB 복원 필요)`);

    const context = await browser.newContext();
    const page = await context.newPage();
    await page.goto('login');
    await page.getByLabel('이름').fill(pending.name);
    await page.getByLabel('메일 주소').fill(pending.email);
    await page.getByRole('button', { name: '로그인' }).click();
    await expect(page).toHaveURL(/\/approval/);
    await expect(page.locator('#approval-title')).toBeVisible();

    // 조직 단위 1 리더(lead01)가 신청한 조직·영역 그대로 담당자로 승인한다.
    await json(
      await leader.send('POST', `api/users/${seed.user.new01}/approve`, {
        roles: [{ role: 'ASSIGNEE', scopeType: 'ORG_UNIT', scopeId: before.orgUnitId }],
        orgUnitId: before.orgUnitId,
        areaIds: before.areaIds,
        version: before.version,
      }),
      200,
      '리더 승인',
    );

    await page.reload();
    await expect(page).toHaveURL(/\/workspace/);
    await expect(page.getByRole('heading', { name: '나의 제출 현황' })).toBeVisible();
    await context.close();
  });
});

test.describe('시연 2~5 과정 일정 @fe0603 @p0', () => {
  test.describe.configure({ mode: 'serial' });
  let course: any;
  const key = `E2E-${runId}-HOL`;

  test('시연 2: 과정 등록 시 템플릿대로 할 일이 생기고 공휴일 마감은 당겨지며 사유가 남는다', async () => {
    // 시작일 기준 -5·-3일 템플릿이 설 연휴(2027-02-05·07)에 걸리도록 시작일을 2027-02-10으로 둔다.
    const created = await createCourse(admin, { key, startDate: '2027-02-10', endDate: '2027-05-10' });
    course = created.course;
    expect(created.generatedTaskCount).toBeGreaterThan(0);

    const tasks = await courseTasks(admin, course.id);
    expect(tasks.length).toBe(created.generatedTaskCount);
    const shifted = tasks.filter((t) => t.rawDate && t.dueDate && t.dueDate < t.rawDate);
    expect(shifted.length, '마감 당김 건수').toBeGreaterThan(0);
    for (const task of shifted) expect(task.shiftReasons.length, `${task.title} 당김 사유`).toBeGreaterThan(0);
    const holidayShift = shifted.find((t) => t.shiftReasons.includes('PUBLIC_HOLIDAY'));
    expect(holidayShift, '공휴일 사유로 당겨진 할 일').toBeTruthy();
  });

  // 할 일 상세는 주소로 바로 열 수 없어(목록 클릭으로만 진입) 화면 확인은 다음 단계로 남긴다.
  test.fixme('시연 2: 할 일 상세 화면에 당김 사유가 표시된다', async () => {});

  let pastCourse: any;
  test('시연 3: 기한 지난 할 일이 담당자 홈에 빨강으로 표시된다', async ({ browser }) => {
    const start = addDays(todayKst(), -45);
    pastCourse = (
      await createCourse(admin, { key: `E2E-${runId}-OVD`, startDate: start, endDate: addDays(todayKst(), 40) })
    ).course;
    const tasks = await courseTasks(assignee, pastCourse.id);
    expect(
      tasks.some((t) => t.status === 'TODO' && t.deadlineState === 'OVERDUE'),
      'OVERDUE 할 일',
    ).toBeTruthy();

    const context = await browser.newContext({ storageState: authFile('assignee') });
    const page = await context.newPage();
    await page.goto('workspace');
    const warning = page.getByText('확인 필요').first();
    await expect(warning).toBeVisible();
    const [color, danger] = await warning.evaluate((el) => [
      getComputedStyle(el).color,
      getComputedStyle(el).getPropertyValue('--ds-danger'),
    ]);
    expect(color).not.toBe('');
    expect(danger.trim(), '위험 색 토큰').not.toBe('');
    const rgb = color.match(/\d+/g)!.map(Number);
    expect(rgb[0], `빨강 계열 색(${color})`).toBeGreaterThan(rgb[1] + 60);
    await context.close();
  });

  let completed: any;
  test('시연 4(웹 대체): 담당자가 메모와 함께 완료 → 리더 화면 처리 기록 → 리더 확인', async ({ browser }) => {
    const tasks = await courseTasks(assignee, pastCourse.id);
    const target =
      tasks.find((t) => t.status === 'TODO' && t.permissions.canComplete && t.needsReview) ??
      tasks.find((t) => t.status === 'TODO' && t.permissions.canComplete);
    expect(target, '완료 가능한 할 일').toBeTruthy();
    const memo = `E2E 완료 메모 ${runId}`;
    completed = await json(
      await assignee.send(
        'POST',
        `api/tasks/${target.id}/complete`,
        { memo, version: target.version },
        { idempotent: true },
      ),
      200,
      '완료',
    );
    expect(completed.status).toBe('DONE');

    const detail = await json(await leader.get(`api/tasks/${target.id}`), 200, '리더 할 일 상세');
    expect(
      detail.logs.some((l: any) => l.action === 'COMPLETE' && l.memo === memo),
      '완료 기록과 메모',
    ).toBeTruthy();

    // 리더 담당자 업무 관리(처리 기록) 화면에 방금 완료한 과정의 제출 건이 보인다.
    const context = await browser.newContext({ storageState: authFile('leader') });
    const page = await context.newPage();
    await page.goto(`workspace?view=review&courseId=${pastCourse.id}`);
    await expect(page.getByRole('heading', { name: '담당자 업무 관리' })).toBeVisible();
    await expect(page.getByRole('cell', { name: new RegExp(pastCourse.name) }).first()).toBeVisible();
    await context.close();

    if (completed.needsReview) {
      const reviewed = await json(
        await leader.send(
          'POST',
          `api/tasks/${target.id}/review`,
          { version: completed.version },
          { idempotent: true },
        ),
        200,
        '리더 확인',
      );
      expect(reviewed.reviewedAt).toBeTruthy();
      completed = reviewed;
    }
  });

  test('시연 5: 종료일 변경 시 미완료 마감만 재계산하고 완료 건은 유지한다', async () => {
    const before = await courseTasks(admin, pastCourse.id);
    const current = await json(await admin.get(`api/courses/${pastCourse.id}`), 200, '과정 조회');
    const patched = await json(
      await admin.send('PATCH', `api/admin/courses/${pastCourse.id}`, {
        endDate: addDays(current.endDate, 21),
        version: current.version,
      }),
      200,
      '종료일 변경',
    );
    expect(patched.recalculatedCount).toBeGreaterThan(0);
    expect(patched.preservedCompletedCount).toBeGreaterThanOrEqual(1);

    const after = await courseTasks(admin, pastCourse.id);
    const done = after.find((t) => t.id === completed.id);
    expect(done.status).toBe('DONE');
    expect(done.dueDate, '완료 건 마감 유지').toBe(before.find((t) => t.id === completed.id).dueDate);
    const changedTodo = after.filter(
      (t) => t.status === 'TODO' && t.dueDate !== before.find((b) => b.id === t.id)?.dueDate,
    );
    expect(changedTodo.length, '재계산된 미완료 건').toBeGreaterThan(0);
  });
});

test.describe('시연 6·7 CSV 가져오기 @fe0603 @p0', () => {
  test.describe.configure({ mode: 'serial' });
  const keys = [1, 2, 3, 4, 5].map((n) => `E2E-${runId}-CSV${n}`);
  const csv = (lastEnd: string) =>
    '﻿' +
    [
      'external_key,business,name,start_date,end_date,capacity,org_unit,assignee_area1',
      ...keys.map(
        (k, i) =>
          `${k},${seed.business.name},E2E 가져오기 ${i + 1},2027-03-02,${i === 4 ? lastEnd : '2027-06-30'},15,${seed.org.org1.name},${accounts.assignee.email}`,
      ),
    ].join('\n') +
    '\n';

  async function preview(content: string) {
    const job = await json(
      await admin.send('POST', 'api/admin/courses/import?dryRun=true', undefined, {
        multipart: { file: { name: 'courses-e2e.csv', mimeType: 'text/csv', buffer: Buffer.from(content, 'utf8') } },
      }),
      201,
      'CSV 미리보기',
    );
    expect(job.status).toBe('PREVIEW');
    return job;
  }
  const apply = async (job: any) =>
    json(
      await admin.send(
        'POST',
        `api/admin/imports/${job.id}/apply`,
        { skipErrorRows: false, previewRevision: job.previewRevision },
        { idempotent: true },
      ),
      200,
      '가져오기 적용',
    );

  let changedCourseId: string;
  test('시연 6: 예시 CSV 5건 미리보기 "추가 5" → 적용', async () => {
    const job = await preview(csv('2027-06-30'));
    expect(job.counts).toMatchObject({ added: 5, changed: 0, error: 0 });
    expect((await apply(job)).status).toBe('APPLIED');
    const list = await json(
      await admin.get(`api/courses?businessId=${seed.business.id}&q=${encodeURIComponent(`E2E-${runId}-CSV`)}&size=20`),
      200,
      '과정 목록',
    );
    const found = list.items.filter((c: any) => keys.includes(c.externalKey));
    expect(found.length).toBe(5);
    changedCourseId = found.find((c: any) => c.externalKey === keys[4]).id;
  });

  test('시연 7: 종료일 1건만 바꾼 파일은 "변경 1" → 적용 후 미완료만 재계산', async () => {
    const tasks = await courseTasks(assignee, changedCourseId);
    const target = tasks.find((t) => t.status === 'TODO' && t.permissions.canComplete && t.dueDate);
    let doneTask: any;
    if (target)
      doneTask = await json(
        await assignee.send(
          'POST',
          `api/tasks/${target.id}/complete`,
          { memo: `E2E ${runId}`, version: target.version },
          { idempotent: true },
        ),
        200,
        '완료',
      );
    const before = await courseTasks(admin, changedCourseId);

    const job = await preview(csv('2027-08-31'));
    expect(job.counts).toMatchObject({ added: 0, changed: 1, unchanged: 4, error: 0 });
    expect((await apply(job)).status).toBe('APPLIED');

    const after = await courseTasks(admin, changedCourseId);
    const recalculated = after.filter(
      (t) => t.status === 'TODO' && t.dueDate !== before.find((b) => b.id === t.id)?.dueDate,
    );
    expect(recalculated.length, '재계산된 미완료 건').toBeGreaterThan(0);
    if (doneTask)
      expect(after.find((t) => t.id === doneTask.id).dueDate, '완료 건 유지').toBe(
        before.find((t) => t.id === doneTask.id).dueDate,
      );
  });
});
