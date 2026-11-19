import { http, HttpResponse } from 'msw';
import { paths } from '../features/auth/authApi.ts';
import { leaderApi } from '../features/leader/leaderApi.ts';
import type { Template, TemplateFields } from '../dev/templateVersions.ts';
import templateSeeds from './fixtures/admin-templates.json';

const endpoint = paths.api + '/admin/templates';
type Row = Template & { businessId: string };
type Dataset = { rows: Row[]; areaIds: string[] };
const businesses = new Map<string, Promise<Dataset>>();

function templatesFor(businessId: string) {
  let dataset = businesses.get(businessId);
  if (!dataset) {
    dataset = leaderApi.lookups('areas', businessId).then(({ items }) => {
      const areaIds = items.filter(item => item.active).map(item => item.id);
      const rows: Row[] = areaIds.length ? templateSeeds.map(({ areaIndex, ...seed }) => ({
        ...seed, base: seed.base as TemplateFields['base'], businessId, id: businessId + '-' + seed.key,
        areaId: areaIds[areaIndex % areaIds.length], performer: '담당자', active: true, version: 1,
      })) : [];
      return { rows, areaIds };
    }).catch(error => {
      businesses.delete(businessId);
      throw error;
    });
    businesses.set(businessId, dataset);
  }
  return dataset;
}

function failure(code: string, status: number) {
  return HttpResponse.json({ error: { code } }, { status });
}

async function findTemplate(id: string) {
  for (const dataset of businesses.values()) {
    const current = await dataset;
    const row = current.rows.find(item => item.id === id);
    if (row) return { row, dataset: current };
  }
}

export const templateHandlers = [
  http.get(endpoint, async ({ request }) => {
    const query = new URL(request.url).searchParams;
    const businessId = query.get('businessId');
    const page = Number(query.get('page') ?? 1);
    const size = Number(query.get('size') ?? 20);
    if (!businessId || !Number.isInteger(page) || page < 1 || !Number.isInteger(size) || size < 1 || size > 100) return failure('INVALID_QUERY', 400);

    const { rows } = await templatesFor(businessId);
    const search = query.get('q')?.trim().toLowerCase();
    const active = query.get('active');
    const filtered = rows.filter(row => (!search || (row.key + ' ' + row.name).toLowerCase().includes(search))
      && (active == null || String(row.active) === active));
    return HttpResponse.json({ items: filtered.slice((page - 1) * size, page * size), page, size,
      totalElements: filtered.length, totalPages: Math.ceil(filtered.length / size) });
  }),
  http.get(endpoint + '/:id', async ({ params }) => {
    const found = await findTemplate(String(params.id));
    return found ? HttpResponse.json(found.row) : failure('NOT_FOUND', 404);
  }),
  http.post(endpoint, async ({ request }) => {
    const input = await request.json() as TemplateFields & { businessId: string };
    if (!input.businessId || !input.key?.trim() || !input.name?.trim() || !input.stage?.trim()) return failure('VALIDATION_ERROR', 422);
    const dataset = await templatesFor(input.businessId);
    if (!dataset.areaIds.includes(input.areaId)) return failure('VALIDATION_ERROR', 422);
    const key = input.key.trim();
    if (dataset.rows.some(row => row.key === key)) return HttpResponse.json({ error: { code: 'VALIDATION_ERROR', fields: [{ field: 'key', code: 'DUPLICATE', message: '이미 사용 중인 키입니다.' }] } }, { status: 422 });

    const row: Row = { ...input, key, id: crypto.randomUUID(), version: 1 };
    dataset.rows.push(row);
    return HttpResponse.json(row, { status: 201 });
  }),
  http.patch(endpoint + '/:id', async ({ request, params }) => {
    const input = await request.json() as Partial<TemplateFields> & { version: number };
    const found = await findTemplate(String(params.id));
    if (!found) return failure('NOT_FOUND', 404);
    const { dataset } = found;
    const index = dataset.rows.findIndex(row => row.id === String(params.id));
    const row = dataset.rows[index];
    if (input.version !== row.version) return failure('VERSION_CONFLICT', 409);
    if (input.areaId !== undefined && !dataset.areaIds.includes(input.areaId)) return failure('VALIDATION_ERROR', 422);
    const updated = { ...row, ...input, id: row.id, key: row.key, businessId: row.businessId, version: row.version + 1 };
    dataset.rows[index] = updated;
    return HttpResponse.json(updated);
  }),
];
