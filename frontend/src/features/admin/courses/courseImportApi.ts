import { request } from '../../../shared/api/http.ts';
import { type Page } from '../../../shared/api/page.ts';

export type ImportStatus = 'ADD' | 'CHANGE' | 'UNCHANGED' | 'ERROR' | 'MISSING';
export type ImportIssue = { field: string; code: string; message: string };
export type ImportRow = {
  rowNumber: number;
  status: ImportStatus;
  key: string | null;
  changes: { field: string; before: unknown; after: unknown }[];
  errors: ImportIssue[];
  warnings: ImportIssue[];
};
export type ImportJob<Kind extends string> = {
  id: string;
  kind: Kind;
  status: 'PREVIEW' | 'APPLIED' | 'CANCELLED' | 'EXPIRED';
  fileName: string;
  createdBy: string;
  createdAt: string;
  expiresAt: string;
  previewRevision: string;
  counts: { added: number; changed: number; unchanged: number; error: number; warning: number };
  missingCoursesCount: number;
  appliedAt: string | null;
};
export type CourseImportJob = ImportJob<'COURSES'>;

export const importJobPath = (id: string) => '/admin/imports/' + encodeURIComponent(id);

export async function previewCourseCsv(file: File) {
  const body = new FormData();
  body.set('file', file);
  const job = await request<CourseImportJob>('/admin/courses/import?dryRun=true', { method: 'POST', body });
  const rows = await readCourseImportRows(job, false);
  const missing = job.missingCoursesCount ? await readCourseImportRows(job, true) : [];
  return { job, rows, missing };
}

async function readCourseImportRows(job: CourseImportJob, missing: boolean) {
  const items: ImportRow[] = [];
  let page = 1;
  let totalPages: number;
  do {
    const query = new URLSearchParams({ page: String(page), size: '100' });
    if (missing) query.set('rowStatus', 'MISSING');
    const result = await request<{ job: CourseImportJob; rows: Page<ImportRow> }>(importJobPath(job.id) + '?' + query);
    items.push(...result.rows.items);
    totalPages = result.rows.totalPages;
    page += 1;
  } while (page <= totalPages);
  return items;
}

export function applyCourseCsv(job: CourseImportJob) {
  return request<CourseImportJob>(importJobPath(job.id) + '/apply', {
    method: 'POST',
    idempotencyKey: job.id,
    body: { skipErrorRows: false, previewRevision: job.previewRevision },
  });
}

export function cancelCourseCsv(job: CourseImportJob) {
  return request<CourseImportJob>(importJobPath(job.id) + '/cancel', { method: 'POST', body: {} });
}
