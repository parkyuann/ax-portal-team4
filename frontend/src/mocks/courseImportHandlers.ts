import { bypass, http, HttpResponse, passthrough } from 'msw';
import { activeRole, ApiError, authApi, paths } from '../features/auth/authApi.ts';
import type { AuthContext } from '../features/auth/types.ts';
import type { CourseFields } from '../features/courses/courseWrite.ts';
import { leaderApi, queryString } from '../features/leader/leaderApi.ts';
import type { Lookup, Page, UserDto } from '../features/leader/leaderApi.ts';
import { kstDate } from '../dev/complianceReport.ts';
import type { CourseImportJob, ImportIssue, ImportRow } from '../dev/courseImportApi.ts';
import { CsvValidationError, isDate, readCsvTable } from '../dev/csvImportMock.ts';

type CourseData = CourseFields & { externalKey: string; businessId: string };
type Course = CourseData & { id: string; version: number; updatedAt?: string };
type Job = { job: CourseImportJob; rows: ImportRow[]; missing: ImportRow[]; pending: CourseData[]; snapshot: string; csv: string };
type Business = { id: string; orgs: Lookup[]; areas: Lookup[]; courses: Course[] };
const maxBytes = 10 * 1024 * 1024;
const reservedFields = ['externalKey', 'businessId', 'name', 'startDate', 'endDate', 'capacity', 'lengthType', 'orgUnitId', 'assignees'] as const;
const jobs = new Map<string, Job>();
const overlays = new Map<string, Map<string, Course>>();
const revisions = new Map<string, number>();
const coursesPath = paths.api + '/courses';
const importsPath = paths.api + '/admin/imports';

function reject(code: string, status: number, message?: string) {
  return HttpResponse.json({ error: { code, message } }, { status });
}

async function admin() {
  const session = await authApi.me();
  if (activeRole(session)?.role !== 'ADMIN') throw new ApiError(403, 'FORBIDDEN', '관리자 권한이 필요합니다.');
  return session;
}

function pageOf<T>(items: T[], page: number, size: number): Page<T> {
  return { items: items.slice((page - 1) * size, page * size), page, size, totalElements: items.length, totalPages: Math.ceil(items.length / size) };
}

function pagination(query: URLSearchParams) {
  const page = Number(query.get('page') ?? 1), size = Number(query.get('size') ?? 20);
  if (!Number.isInteger(page) || !Number.isInteger(size) || page < 1 || size < 1 || size > 100) throw new ApiError(400, 'INVALID_QUERY', '페이지 범위를 확인해 주세요.');
  return { page, size };
}

async function allPages<T>(load: (page: number) => Promise<Page<T>>) {
  const first = await load(1);
  const items = [...first.items];
  for (let page = 2; page <= first.totalPages; page += 1) items.push(...(await load(page)).items);
  return items;
}

function courseKey(businessId: string, externalKey: string) {
  return JSON.stringify([businessId, externalKey]);
}

async function listCourses(origin: string, userId: string, businessId: string) {
  const courses = await allPages<Course>(async page => {
    const url = new URL(coursesPath + '?' + queryString({ businessId, page, size: 100 }), origin);
    const response = await fetch(bypass(url, { credentials: 'same-origin' }));
    if (!response.ok) throw new ApiError(response.status, 'COURSES_UNAVAILABLE', '기존 과정 목록을 불러오지 못했습니다.');
    return response.json();
  });
  const result = new Map(courses.map(course => [course.externalKey, { ...course, businessId }]));
  for (const course of overlays.get(userId)?.values() ?? []) {
    if (course.businessId === businessId) result.set(course.externalKey, course);
  }
  return [...result.values()];
}

function isEligible(user: UserDto, business: Business) {
  return user.status === 'ACTIVE' && (business.orgs.some(org => org.id === user.orgUnitId)
    || user.roles.some(role => role.businessId === business.id));
}

function compare(before: CourseData | undefined, after: CourseData) {
  const normalize = (field: typeof reservedFields[number], value: unknown) => field === 'assignees'
    ? (value as CourseFields['assignees']).filter(group => group.userIds.length)
      .map(group => ({ areaId: group.areaId, userIds: [...new Set(group.userIds)].sort() })).sort((a, b) => a.areaId.localeCompare(b.areaId))
    : value;
  return reservedFields.flatMap(field => {
    const previous = before ? normalize(field, before[field]) : null;
    const current = normalize(field, after[field]);
    return JSON.stringify(previous) === JSON.stringify(current) ? [] : [{ field, before: previous, after: current }];
  });
}

async function review(csv: string, origin: string, context: AuthContext) {
  const { columns, records } = readCsvTable(csv);
  if (!records.length || records.length > 10000) throw new CsvValidationError('CSV는 1~10,000개 데이터 행을 포함해야 합니다.');
  const field = (row: string[], name: string) => row[columns.indexOf(name)] ?? '';
  const businessNames = [...new Set(records.map(row => field(row, 'business')))];
  const [users, lookup] = await Promise.all([
    allPages(page => leaderApi.users({ page, size: 100, status: 'ACTIVE' })),
    Promise.all(businessNames.flatMap(name => {
      const business = context.availableBusinesses.find(item => item.name === name);
      if (!business) return [];
      return [Promise.all([
        leaderApi.lookups('org-units', business.id),
        leaderApi.lookups('areas', business.id),
        listCourses(origin, context.user.id, business.id),
      ]).then(([orgs, areas, courses]) => [name, { id: business.id, orgs: orgs.items, areas: areas.items, courses }] as const)];
    })),
  ]);
  const businesses = new Map(lookup);
  const contacts = new Map(users.map(user => [user.email.toLowerCase(), user]));
  const frequencies = new Map<string, number>();
  for (const row of records) {
    const key = courseKey(field(row, 'business'), field(row, 'external_key'));
    frequencies.set(key, (frequencies.get(key) ?? 0) + 1);
  }

  const pending: CourseData[] = [];
  const rows = records.map((record, index): ImportRow => {
    const externalKey = field(record, 'external_key');
    const businessName = field(record, 'business');
    const business = businesses.get(businessName);
    const name = field(record, 'name');
    const startDate = field(record, 'start_date'), endDate = field(record, 'end_date');
    const rawCapacity = field(record, 'capacity');
    const capacity = Number(rawCapacity);
    const rawLength = field(record, 'length_type');
    const lengthType = rawLength === '장기' ? 'LONG' : rawLength === '단기' ? 'SHORT' : undefined;
    const org = business?.orgs.find(item => item.name === field(record, 'org_unit') && item.active);
    const errors: ImportIssue[] = [], warnings: ImportIssue[] = [];
    const error = (field: string, message: string, code = 'INVALID') => errors.push({ field, message, code });
    if (!externalKey || externalKey.length > 100) error('external_key', '외부 키를 확인해 주세요.');
    if (externalKey && (frequencies.get(courseKey(businessName, externalKey)) ?? 0) > 1) error('external_key', '파일 내 외부 키가 중복됩니다.', 'DUPLICATE');
    if (!name || name.length > 200) error('name', '과정명을 확인해 주세요.');
    if (!business) error('business', '관리할 수 있는 사업을 찾지 못했습니다.');
    else if (!org) error('org_unit', '사업의 활성 조직을 찾지 못했습니다.');
    if (!isDate(startDate) || !isDate(endDate) || startDate > endDate) error('start_date', '시작일·종료일을 확인해 주세요.');
    if (!/^\d+$/.test(rawCapacity) || !Number.isInteger(capacity) || capacity > 2147483647) error('capacity', '정원은 0 이상의 정수여야 합니다.');
    if (!lengthType) error('length_type', '과정 유형은 장기 또는 단기여야 합니다.');

    const assignees: CourseFields['assignees'] = [];
    if (business) for (const column of columns.filter(value => value.startsWith('assignee_'))) {
      const emails = [...new Set(field(record, column).toLowerCase().split(';').map(email => email.trim()).filter(Boolean))];
      if (!emails.length) continue;
      const area = business.areas.find(item => item.code === column.slice('assignee_'.length) && item.active);
      if (!area) { error(column, '사업의 활성 영역을 찾지 못했습니다.'); continue; }
      const userIds = emails.flatMap(email => {
        const user = contacts.get(email);
        if (user && isEligible(user, business)) return [user.id];
        warnings.push({ field: column, code: 'ASSIGNEE_NOT_FOUND', message: '유효한 담당자 계정을 찾지 못해 배정에서 제외했습니다.' });
        return [];
      });
      if (userIds.length) assignees.push({ areaId: area.id, userIds });
    }
    if (errors.length || !business || !org || !lengthType) return { rowNumber: index + 2, status: 'ERROR', key: externalKey || null, changes: [], errors, warnings };

    const next: CourseData = { externalKey, businessId: business.id, name, startDate, endDate, capacity, lengthType, orgUnitId: org.id, assignees };
    const previous = business.courses.find(row => row.externalKey === externalKey);
    const changes = compare(previous, next);
    const status = !previous ? 'ADD' : changes.length ? 'CHANGE' : 'UNCHANGED';
    if (status !== 'UNCHANGED') pending.push(next);
    return { rowNumber: index + 2, status, key: externalKey, changes, errors, warnings };
  });

  const missing: ImportRow[] = lookup.flatMap(([name, business]) => business.courses
    .filter(course => !frequencies.has(courseKey(name, course.externalKey)))
    .map(course => ({ rowNumber: 0, status: 'MISSING' as const, key: course.externalKey, changes: [], errors: [], warnings: [] })))
    .map((row, index) => ({ ...row, rowNumber: index + 1 }));
  const snapshot = JSON.stringify(lookup.map(([name, business]) => ({
    name, courses: [...business.courses].sort((a, b) => a.externalKey.localeCompare(b.externalKey)),
  })));
  const count = (status: ImportRow['status']) => rows.filter(row => row.status === status).length;
  return { rows, missing, pending, snapshot, counts: {
    added: count('ADD'), changed: count('CHANGE'), unchanged: count('UNCHANGED'), error: count('ERROR'), warning: rows.filter(row => row.warnings.length).length,
  } };
}

function withAdmin(
  action: (context: AuthContext) => Promise<Response> | Response,
) {
  return admin().then(action).catch(error => {
    if (error instanceof ApiError) return reject(error.code ?? 'INTERNAL_ERROR', error.status || 500, error.message);
    if (error instanceof CsvValidationError) return reject('VALIDATION_ERROR', 422, error.message);
    return reject('INTERNAL_ERROR', 500);
  });
}

function ownedJob(id: string, actor: string) {
  const entry = jobs.get(id);
  if (!entry || entry.job.createdBy !== actor) throw new ApiError(404, 'NOT_FOUND', '가져오기 검증 결과를 찾을 수 없습니다.');
  if (entry.job.status === 'PREVIEW' && Date.now() >= Date.parse(entry.job.expiresAt)) entry.job.status = 'EXPIRED';
  return entry;
}

export const courseImportHandlers = [
  http.post(paths.api + '/admin/courses/import', ({ request }) => withAdmin(async context => {
    if (new URL(request.url).searchParams.get('dryRun') !== 'true') return reject('INVALID_QUERY', 400);
    const file = (await request.formData()).get('file');
    if (!(file instanceof File) || !/\.csv$/i.test(file.name) || !file.size || file.size > maxBytes) return reject('VALIDATION_ERROR', 422);
    let csv: string;
    try { csv = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()); }
    catch { return reject('VALIDATION_ERROR', 422, 'UTF-8 CSV 파일을 선택해 주세요.'); }
    const plan = await review(csv, request.url, context);
    const now = Date.now();
    const job: CourseImportJob = {
      id: crypto.randomUUID(), kind: 'COURSES', status: 'PREVIEW', fileName: file.name, createdBy: context.user.id,
      createdAt: new Date(now).toISOString(), expiresAt: new Date(now + 86400000).toISOString(),
      previewRevision: crypto.randomUUID(), counts: plan.counts, missingCoursesCount: plan.missing.length, appliedAt: null,
    };
    jobs.set(job.id, { ...plan, job, csv });
    return HttpResponse.json(job, { status: 201 });
  })),
  http.get(importsPath + '/:id', ({ request, params }) => withAdmin(context => {
    const { job, rows, missing } = ownedJob(String(params.id), context.user.id);
    const query = new URL(request.url).searchParams;
    const { page, size } = pagination(query);
    const rowStatus = query.get('rowStatus');
    const visible = rowStatus === 'MISSING' ? missing : rowStatus ? rows.filter(row => row.status === rowStatus) : rows;
    return HttpResponse.json({ job, rows: pageOf(visible, page, size) });
  })),
  http.post(importsPath + '/:id/cancel', ({ params }) => withAdmin(context => {
    const { job } = ownedJob(String(params.id), context.user.id);
    if (job.status === 'CANCELLED') return HttpResponse.json(job);
    if (job.status !== 'PREVIEW') return reject('INVALID_IMPORT_STATE', 409);
    job.status = 'CANCELLED';
    return HttpResponse.json(job);
  })),
  http.post(importsPath + '/:id/apply', ({ request, params }) => withAdmin(async context => {
    const entry = ownedJob(String(params.id), context.user.id), { job } = entry;
    const body = await request.json() as { previewRevision?: string; skipErrorRows?: boolean };
    if (!request.headers.get('Idempotency-Key')) return reject('VALIDATION_ERROR', 422);
    if (job.status === 'APPLIED') return HttpResponse.json(job);
    if (job.status !== 'PREVIEW') return reject('INVALID_IMPORT_STATE', 409);
    if (body.previewRevision !== job.previewRevision) return reject('PREVIEW_STALE', 409);
    if (job.counts.error && body.skipErrorRows !== true) return reject('VALIDATION_ERROR', 422);
    const revision = revisions.get(context.user.id) ?? 0;
    const current = await review(entry.csv, request.url, context);
    if (job.status === ('APPLIED' as CourseImportJob['status'])) return HttpResponse.json(job);
    if (job.status !== 'PREVIEW') return reject('INVALID_IMPORT_STATE', 409);
    if (revision !== (revisions.get(context.user.id) ?? 0) || current.snapshot !== entry.snapshot || JSON.stringify(current.rows) !== JSON.stringify(entry.rows)) return reject('PREVIEW_STALE', 409);
    const touched = overlays.get(context.user.id) ?? new Map<string, Course>();
    const appliedAt = new Date().toISOString();
    for (const course of current.pending) touched.set(courseKey(course.businessId, course.externalKey), {
      ...course, id: 'msw-csv-' + crypto.randomUUID(), version: 1, updatedAt: appliedAt,
    });
    overlays.set(context.user.id, touched);
    revisions.set(context.user.id, revision + 1);
    job.status = 'APPLIED';
    job.appliedAt = appliedAt;
    return HttpResponse.json(job);
  })),
  http.get(coursesPath, ({ request }) => {
    if (!overlays.size) return passthrough();
    return authApi.me().then(async context => {
      if (activeRole(context)?.role !== "ADMIN") return passthrough();
      const query = new URL(request.url).searchParams, businessId = query.get('businessId');
      if (!businessId || !Array.from(overlays.get(context.user.id)?.values() ?? []).some(row => row.businessId === businessId)) return passthrough();
      const { page, size } = pagination(query);
      const day = kstDate(new Date()), search = query.get('q')?.trim().toLowerCase();
      const status = query.get('status'), org = query.get('orgUnitId'), area = query.get('areaId');
      const rows = (await listCourses(request.url, context.user.id, businessId)).filter(row => {
        const state = row.startDate > day ? 'UPCOMING' : row.endDate < day ? 'ENDED' : 'ONGOING';
        return (!status || status === state) && (!search || (row.externalKey + ' ' + row.name).toLowerCase().includes(search))
          && (!org || row.orgUnitId === org) && (!area || row.assignees.some(group => group.areaId === area));
      }).sort((a, b) => (b.updatedAt ?? '').localeCompare(a.updatedAt ?? '') || a.id.localeCompare(b.id));
      return HttpResponse.json(pageOf(rows, page, size));
    }).catch(error => error instanceof ApiError ? reject(error.code ?? "COURSES_UNAVAILABLE", error.status || 500) : reject("INTERNAL_ERROR", 500));
  }),
  http.get(coursesPath + '/:id', ({ params }) => {
    const id = String(params.id);
    if (!id.startsWith('msw-csv-')) return passthrough();
    return withAdmin(context => {
      const row = [...(overlays.get(context.user.id)?.values() ?? [])].find(item => item.id === id);
      return row ? HttpResponse.json(row) : reject('NOT_FOUND', 404);
    });
  }),
];
