import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';

export interface LeaderDocument {
  id: string;
  businessId: string;
  title: string;
  typeId: string;
  effectiveDate: string;
  sourceType: 'FILE' | 'LINK';
  url: string | null;
  fileName: string | null;
  fileSize: number | null;
  pageCount: number | null;
  indexStatus: 'NONE' | 'QUEUED' | 'PROCESSING' | 'READY' | 'NO_TEXT' | 'FAILED';
  fileReplacedAt: string | null;
  fileRemovedAt: string | null;
  active: boolean;
  version: number;
  createdAt: string;
  editionState?: DocumentEditionState | null;
}
export type DocumentEditionState = 'CURRENT' | 'PREVIOUS' | 'FUTURE';
export const editionLabels: Record<DocumentEditionState, string> = {
  CURRENT: '현재 판',
  PREVIOUS: '이전 판',
  FUTURE: '시행 예정',
};
export interface DocumentPreviewPage {
  heading: string;
  sections: { title: string; lines: string[] }[];
}
export const documentApi = {
  list: (businessId: string, q: string, page: number, signal?: AbortSignal) =>
    request<Page<LeaderDocument>>('/documents?' + queryString({ businessId, q, page, size: 6 }), { signal }),
  detail: (id: string, signal?: AbortSignal) =>
    request<LeaderDocument>(`/documents/${encodeURIComponent(id)}`, { signal }),
  file: (id: string, signal?: AbortSignal) =>
    request<Blob>(`/documents/${encodeURIComponent(id)}/file`, { signal, responseType: 'pdf' }),
};
export function documentExternalUrl(value: string | null) {
  if (!value) return null;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && !url.username && !url.password ? url.href : null;
  } catch {
    return null;
  }
}
