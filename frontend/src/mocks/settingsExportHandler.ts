import { http, HttpResponse } from 'msw';
import { paths } from '../features/auth/authApi.ts';

const records: Record<string, object[]> = {
  templates: [{ key: 'T-01', name: '예시 업무 1', base: 'START', offset: 0 }],
  lists: [{ code: 'ORG1', name: '조직 단위 1' }],
  settings: [{ date: '2026-12-31', name: '예시 휴무일', source: 'MANUAL' }],
  intents: [{ code: 'INTENT-1', name: '일정 확인' }],
  qa: [],
};

export const settingsExportHandler = http.get(paths.api + '/admin/export', ({ request }) => {
  const kind = new URL(request.url).searchParams.get('kind') ?? '';
  if (!Object.hasOwn(records, kind)) {
    return HttpResponse.json({ error: { code: 'VALIDATION_ERROR' } }, { status: 422 });
  }
  return HttpResponse.json({ formatVersion: 1, kind, exportedAt: new Date().toISOString(), records: records[kind] }, {
    headers: { 'Content-Disposition': 'attachment; filename="settings-' + kind + '.json"' },
  });
});
