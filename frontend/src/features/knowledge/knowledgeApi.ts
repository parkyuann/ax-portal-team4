import type { LeaderDocument } from '../documents/documentApi.ts';
import { ApiError, request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';

// API 명세 v0.8.1 §12 NLP01–11, §15 Intent·IntentExample·QA·QuestionLog 모델.
export type IntentTargetType = 'QA' | 'DOC' | 'SCREEN';
export type AskResultType = 'ANSWER' | 'CANDIDATES' | 'DOCUMENTS' | 'SCREEN' | 'NO_ANSWER';
export type QuestionLogStatus = 'OPEN' | 'RESOLVED';
export type QuestionFeedbackKind = 'NO_SUITABLE_CANDIDATE' | 'ANSWER_NOT_HELPFUL' | 'PRIVACY_REDACTED';

export interface Intent {
  id: string;
  businessId: string;
  key: string;
  name: string;
  targetType: IntentTargetType;
  targetKey: string;
  active: boolean;
  version: number;
}
export interface IntentExample {
  id: string;
  intentId: string;
  question: string;
  active: boolean;
  version: number;
}
export interface QaItem {
  id: string;
  businessId: string;
  key: string;
  question: string;
  answer: string;
  documentId: string | null;
  page: number | null;
  active: boolean;
  version: number;
}
export interface QuestionLog {
  id: string;
  businessId: string;
  question: string;
  resultType: AskResultType;
  intentId: string | null;
  noAnswer: boolean;
  feedbackKind?: QuestionFeedbackKind | null;
  selectedIntentId: string | null;
  status: QuestionLogStatus;
  resolution: string | null;
  linkedIntentId: string | null;
  createdAt: string;
  version: number;
}

export interface IntentWrite {
  businessId: string;
  key: string;
  name: string;
  targetType: IntentTargetType;
  targetKey: string;
  active?: boolean;
}
export interface IntentPatch {
  name?: string;
  targetType?: IntentTargetType;
  targetKey?: string;
  active?: boolean;
  version: number;
}
export interface QaWrite {
  businessId: string;
  key: string;
  question: string;
  answer: string;
  documentId?: string | null;
  page?: number | null;
  active?: boolean;
}
export interface QaPatch {
  question?: string;
  answer?: string;
  documentId?: string | null;
  page?: number | null;
  active?: boolean;
  version: number;
}
export interface QuestionLogPatch {
  status: QuestionLogStatus;
  resolution?: string | null;
  linkedIntentId?: string | null;
  version: number;
}

export const maxPageSize = 100;
const id = encodeURIComponent;

export const knowledgeApi = {
  intents: (query: { businessId: string; q?: string; page?: number; size?: number }, signal?: AbortSignal) =>
    request<Page<Intent>>('/admin/intents?' + queryString(query), { signal }),
  createIntent: (body: IntentWrite) => request<Intent>('/admin/intents', { method: 'POST', body }),
  updateIntent: (intentId: string, body: IntentPatch) =>
    request<Intent>('/admin/intents/' + id(intentId), { method: 'PATCH', body }),
  examples: (intentId: string, query: { page?: number; size?: number } = {}, signal?: AbortSignal) =>
    request<Page<IntentExample>>(`/admin/intents/${id(intentId)}/examples?` + queryString(query), { signal }),
  createExample: (intentId: string, question: string) =>
    request<IntentExample>(`/admin/intents/${id(intentId)}/examples`, {
      method: 'POST',
      body: { question: question.trim() },
    }),
  updateExample: (exampleId: string, body: { question?: string; active?: boolean; version: number }) =>
    request<IntentExample>('/admin/examples/' + id(exampleId), { method: 'PATCH', body }),
  qa: (query: { businessId: string; q?: string; page?: number; size?: number }, signal?: AbortSignal) =>
    request<Page<QaItem>>('/admin/qa?' + queryString(query), { signal }),
  createQa: (body: QaWrite) => request<QaItem>('/admin/qa', { method: 'POST', body }),
  updateQa: (qaId: string, body: QaPatch) => request<QaItem>('/admin/qa/' + id(qaId), { method: 'PATCH', body }),
  questionLogs: (
    query: { businessId: string; noAnswer?: boolean; status?: QuestionLogStatus; page?: number; size?: number },
    signal?: AbortSignal,
  ) =>
    request<Page<QuestionLog>>(
      '/admin/question-logs?' +
        queryString({ ...query, noAnswer: query.noAnswer === undefined ? undefined : String(query.noAnswer) }),
      { signal },
    ),
  updateQuestionLog: (logId: string, body: QuestionLogPatch) =>
    request<QuestionLog>('/admin/question-logs/' + id(logId), { method: 'PATCH', body }),
  /** DOC01. Q&A 출처와 문서 대상 의도를 고를 때 쓴다. */
  documents: (query: { businessId: string; page?: number; size?: number }, signal?: AbortSignal) =>
    request<Page<LeaderDocument>>('/documents?' + queryString(query), { signal }),
};

/** 물어보기 화면 이동(resolveChatScreen)이 처리하는 내부 경로. 서버 허용 목록이 설정돼 있으면 그쪽이 우선한다. */
export const screenPathSuggestions = ['/my-tasks', '/tasks', '/documents', '/organization'];

/** 목록 API를 끝까지 받는다. 너무 많으면 maxPages에서 멈추고 truncated로 알린다. */
export async function allPages<T>(load: (page: number, size: number) => Promise<Page<T>>, maxPages = 20) {
  const items: T[] = [];
  for (let page = 1; ; page += 1) {
    const result = await load(page, maxPageSize);
    items.push(...result.items);
    if (page >= result.totalPages || !result.items.length)
      return { items, truncated: false, total: result.totalElements };
    if (page >= maxPages) return { items, truncated: true, total: result.totalElements };
  }
}

const errorMessages: Record<string, string> = {
  VERSION_CONFLICT: '다른 사용자가 먼저 변경했습니다. 목록을 다시 불러온 뒤 확인해 주세요.',
  INTENT_KEY_EXISTS: '이미 등록된 의도 키입니다.',
  QA_KEY_EXISTS: '이미 등록된 Q&A 키입니다.',
  INDEX_UPDATE_FAILED: '저장했지만 검색 반영에 실패했습니다. 잠시 후 다시 시도해 주세요.',
  VALIDATION_ERROR: '입력값을 확인해 주세요. 대상 키·문서·화면 경로가 올바른지, 비활성 대상이 아닌지 확인해 주세요.',
  NOT_FOUND: '대상을 찾을 수 없습니다. 목록을 다시 불러와 주세요.',
  FORBIDDEN: '이 작업에 대한 권한이 없습니다.',
};

export function knowledgeErrorMessage(error: unknown) {
  if (error instanceof ApiError) {
    if (error.code === 'VALIDATION_ERROR' && error.status >= 400 && error.status < 500) {
      const details = error.fields
        .filter((item) => typeof item?.message === 'string' && item.message.trim())
        .map((item) => (item.field ? `${item.field}: ${item.message?.trim()}` : item.message?.trim()));
      if (details.length) return details.join(' · ');
    }
    return (error.code && errorMessages[error.code]) || error.message;
  }
  return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.';
}

export const resultTypeLabels: Record<AskResultType, string> = {
  ANSWER: '등록 답변',
  CANDIDATES: '후보 제시',
  DOCUMENTS: '문서 발췌',
  SCREEN: '화면 안내',
  NO_ANSWER: '답 없음',
};
export const targetTypeLabels: Record<IntentTargetType, string> = { QA: '등록 Q&A', DOC: '문서', SCREEN: '화면' };
