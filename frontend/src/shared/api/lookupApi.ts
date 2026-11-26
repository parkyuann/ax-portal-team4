import { request } from './http.ts';
import { queryString } from './page.ts';

// 사업별 기준 목록(영역·조직 단위·문서 유형).
export interface Lookup {
  id: string;
  businessId: string;
  code: string;
  name: string;
  active: boolean;
  order: number;
}

export const lookupApi = {
  list: (kind: 'areas' | 'org-units' | 'document-types', businessId: string, signal?: AbortSignal) =>
    request<{ items: Lookup[] }>(`/lists/${kind}?` + queryString({ businessId }), { signal }),
};
