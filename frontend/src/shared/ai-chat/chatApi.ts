import { paths } from '../../features/auth/authApi.ts';
import { request } from '../api/http.ts';

export type Citation = {
  documentId: string;
  title: string;
  page: number;
  excerpt: string;
  fileVersion?: number | null;
  fileUrl?: string | null;
};
type Candidate = { intentId: string; name: string; score: number };
type QaChoice = { qaId: string; question: string };
type AskResult = {
  logId: string;
  resultType: 'ANSWER' | 'DOCUMENTS' | 'CANDIDATES' | 'SCREEN' | 'NO_ANSWER';
  answer: { text: string } | null;
  citations: Citation[];
  candidates: Candidate[];
  intentId?: string | null;
  qaChoices?: QaChoice[] | null;
  screenPath: string | null;
};

export function citationHref(source: Citation) {
  const path = '/documents/' + encodeURIComponent(source.documentId) + '/file';
  const suffix = (version: number) => path + '?fileVersion=' + version + '#page=' + source.page;
  const version = source.fileVersion;
  if (typeof version === 'number' && Number.isSafeInteger(version) && version > 0) {
    if (source.fileUrl && source.fileUrl !== '/api' + suffix(version)) return undefined;
    return paths.api + suffix(version);
  }
  if (version == null && source.fileUrl == null) return paths.api + path + '#page=' + source.page;
  if (typeof source.fileUrl !== 'string') return undefined;
  const urlVersion = Number(source.fileUrl.match(/\?fileVersion=([1-9]\d*)#/)?.[1]);
  if (Number.isSafeInteger(urlVersion) && source.fileUrl === '/api' + suffix(urlVersion)) {
    return paths.api + suffix(urlVersion);
  }
}

export const sourceKey = (source: Citation) =>
  JSON.stringify([source.documentId, source.page, source.excerpt, citationHref(source)]);

export function presentAnswer(result: AskResult) {
  const citations = (Array.isArray(result?.citations) ? result.citations : [])
    .filter(
      (source) =>
        typeof source?.documentId === 'string' &&
        source.documentId &&
        typeof source.title === 'string' &&
        source.title.trim() &&
        Number.isInteger(source.page) &&
        source.page > 0,
    )
    .map((source) => ({ ...source, excerpt: typeof source.excerpt === 'string' ? source.excerpt.trim() : '' }))
    .filter((source, index, all) => all.findIndex((item) => sourceKey(item) === sourceKey(source)) === index);
  const candidates = [...(Array.isArray(result?.candidates) ? result.candidates : [])]
    .filter(
      (candidate) =>
        typeof candidate?.intentId === 'string' &&
        candidate.intentId &&
        typeof candidate.name === 'string' &&
        candidate.name.trim() &&
        Number.isFinite(candidate.score),
    )
    .sort((a, b) => b.score - a.score)
    .filter((candidate, index, all) => all.findIndex((item) => item.intentId === candidate.intentId) === index)
    .slice(0, 3);
  const intentId = typeof result?.intentId === 'string' ? result.intentId : '';
  const qaChoices = (intentId && Array.isArray(result.qaChoices) ? result.qaChoices : [])
    .filter(
      (choice) =>
        typeof choice?.qaId === 'string' &&
        choice.qaId &&
        typeof choice.question === 'string' &&
        choice.question.trim(),
    )
    .filter((choice, index, all) => all.findIndex((item) => item.qaId === choice.qaId) === index);
  const base = {
    logId: typeof result?.logId === 'string' ? result.logId : '',
    citations: [] as Citation[],
    candidates: [] as Candidate[],
    qaChoices: [] as QaChoice[],
    intentId,
    screenPath: '',
    text: '',
    documentOnly: false,
  };
  switch (result?.resultType) {
    case 'ANSWER':
      if (typeof result.answer?.text === 'string' && result.answer.text.trim())
        return { ...base, citations, text: result.answer.text.trim() };
      break;
    case 'DOCUMENTS':
      if (citations.length) {
        const text = citations.some((source) => source.excerpt)
          ? '관련 문서에서 찾은 내용이에요.'
          : '관련 문서를 확인해 주세요.';
        return { ...base, citations, documentOnly: true, text };
      }
      break;
    case 'CANDIDATES':
      if (qaChoices.length) return { ...base, qaChoices, text: '어떤 내용을 찾고 계신가요?' };
      if (candidates.length) return { ...base, candidates, text: '어떤 내용을 찾고 계신가요?' };
      break;
    case 'SCREEN':
      if (typeof result.screenPath === 'string' && /^\/(?!\/)[A-Za-z0-9\-._~/]*$/.test(result.screenPath)) {
        return { ...base, screenPath: result.screenPath, text: '관련 업무 화면에서 확인할 수 있어요.' };
      }
      break;
  }
  return { ...base, text: '' };
}

export type ChatAnswer = ReturnType<typeof presentAnswer>;
export type ChatTurn = { question: string; answer: ChatAnswer; handled?: 'selected' | 'reported' };
type Selection = { intentId: string; qaId?: string };

export function selectedTurn(question: string, answer: ChatAnswer): ChatTurn {
  return { question, answer, handled: answer.candidates.length || answer.qaChoices.length ? undefined : 'selected' };
}

export const chatApi = {
  ask: (businessId: string, question: string, signal: AbortSignal) =>
    request<AskResult>('/ask', { method: 'POST', body: { businessId, question }, signal }).then(presentAnswer),
  select: (logId: string, body: Selection, signal: AbortSignal) =>
    request<AskResult>('/ask/' + encodeURIComponent(logId) + '/selection', { method: 'POST', body, signal }).then(
      presentAnswer,
    ),
  report: (logId: string, signal: AbortSignal) =>
    request('/ask/' + encodeURIComponent(logId) + '/no-answer', { method: 'POST', body: {}, signal }),
};
