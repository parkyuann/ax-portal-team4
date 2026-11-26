// 백엔드 /api 호출의 공통 처리: CSRF 헤더, 멱등 키, 오류 응답을 ApiError로 바꾸는 규칙.
export const apiBase = `${(import.meta.env?.BASE_URL ?? '/').replace(/\/$/, '')}/api`;
let csrfToken: string | undefined;

export function setCsrfToken(token: string) {
  csrfToken = token;
}
export function clearCsrfToken() {
  csrfToken = undefined;
}
export function hasCsrfToken() {
  return Boolean(csrfToken);
}

// CSRF 토큰을 새로 받는 함수(인증 모듈이 등록). 변경 요청마다 /auth/config를 먼저 부르지 않아도 되게 한다.
let csrfRefresher: (() => Promise<unknown>) | undefined;
let csrfRefreshing: Promise<unknown> | undefined;
export function setCsrfRefresher(refresher: (() => Promise<unknown>) | undefined) {
  csrfRefresher = refresher;
}
function refreshCsrfToken() {
  // 동시에 여러 변경 요청이 토큰을 기다려도 /auth/config는 한 번만 부른다.
  csrfRefreshing ??= csrfRefresher!().finally(() => {
    csrfRefreshing = undefined;
  });
  return csrfRefreshing;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string | undefined;
  readonly requestId: string | undefined;
  readonly fields: ApiFieldError[];
  constructor(
    status: number,
    code: string | undefined,
    message: string,
    requestId?: string,
    fields: ApiFieldError[] = [],
  ) {
    super(message);
    this.status = status;
    this.code = code;
    this.requestId = requestId;
    this.fields = fields;
  }
}

export type ApiFieldError = { field?: string; code?: string; message?: string };

const DEFAULT_ERROR_MESSAGE = '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.';

/** 모든 화면에서 같은 뜻으로 쓰는 오류 코드의 문구. */
const commonErrorMessages: Record<string, string> = {
  UNAUTHENTICATED: '로그인이 필요합니다.',
  FORBIDDEN: '이 작업에 대한 권한이 없습니다.',
  APPROVAL_REQUIRED: '가입 승인 후 이용할 수 있습니다.',
  USER_INACTIVE: '이용이 중지된 계정입니다. 관리자에게 문의해 주세요.',
  INVALID_CREDENTIALS: '가입한 이메일과 이름을 확인해 주세요.',
  EMPLOYEE_NOT_FOUND: '등록된 사용자 정보를 찾을 수 없습니다. 이메일과 이름을 확인하거나 관리자에게 문의해 주세요.',
  SESSION_EXPIRED: '로그인이 만료되었습니다. 다시 로그인해 주세요.',
  CSRF_INVALID: '인증 정보가 만료되었습니다. 다시 시도해 주세요.',
  EMAIL_ALREADY_EXISTS: '이미 가입된 이메일입니다. 로그인하거나 관리자에게 문의해 주세요.',
  REGISTRATION_CLOSED: '현재 회원가입을 받지 않습니다. 관리자에게 문의해 주세요.',
  INVALID_APPLICATION_STATE: '가입 상태가 변경되었습니다. 상태를 다시 확인해 주세요.',
};

/**
 * 오류 문구 우선순위: 호출별 문구 → 공통 문구 → 서버 message(4xx만) → 기본 문구.
 * 5xx의 서버 message는 내부 정보가 섞일 수 있어 쓰지 않는다.
 */
export function resolveErrorMessage(
  status: number,
  code: string | undefined,
  serverMessage: unknown,
  overrides: Record<string, string> = {},
) {
  if (code && overrides[code]) return overrides[code];
  if (code && commonErrorMessages[code]) return commonErrorMessages[code];
  if (status >= 400 && status < 500 && typeof serverMessage === 'string' && serverMessage.trim())
    return serverMessage.trim();
  return DEFAULT_ERROR_MESSAGE;
}

type RequestOptions = {
  method?: string;
  body?: unknown;
  signal?: AbortSignal;
  idempotencyKey?: string;
  responseType?: 'json' | 'pdf';
  errorMessages?: Record<string, string>;
};

/**
 * 변경 요청(GET 외)은 토큰이 없으면 먼저 받고, 세션이 바뀌어 CSRF_INVALID가 오면 토큰을 다시 받아 한 번만 재시도한다.
 * CSRF 필터에서 거절된 요청은 서버에서 처리되지 않았으므로 재시도해도 중복 처리되지 않는다.
 */
export async function request<T = unknown>(path: string, options: RequestOptions = {}): Promise<T> {
  const mutating = (options.method ?? 'GET') !== 'GET';
  if (mutating && !csrfToken && csrfRefresher) await refreshCsrfToken();
  try {
    return await send<T>(path, options);
  } catch (err) {
    if (!mutating || !csrfRefresher || !(err instanceof ApiError) || err.code !== 'CSRF_INVALID') throw err;
    clearCsrfToken();
    await refreshCsrfToken();
    return send<T>(path, options);
  }
}

async function send<T>(
  path: string,
  { method = 'GET', body, signal, idempotencyKey, responseType = 'json', errorMessages }: RequestOptions,
): Promise<T> {
  const headers = new Headers({ Accept: responseType === 'pdf' ? 'application/pdf' : 'application/json' });
  if (idempotencyKey) headers.set('Idempotency-Key', idempotencyKey);
  if (method !== 'GET') {
    if (!csrfToken) throw new ApiError(0, 'CSRF_MISSING', '인증 설정을 다시 확인해 주세요.');
    headers.set('X-CSRF-Token', csrfToken);
    if (!(body instanceof FormData)) headers.set('Content-Type', 'application/json');
  }
  let response;
  try {
    response = await fetch(apiBase + path, {
      method,
      headers,
      credentials: 'same-origin',
      cache: 'no-store',
      signal,
      body: body === undefined || body instanceof FormData ? body : JSON.stringify(body),
    });
  } catch (err) {
    if (err instanceof Error && err.name === 'AbortError') throw err;
    throw new ApiError(
      0,
      'NETWORK_ERROR',
      '서비스에 연결할 수 없습니다. 잠시 후 다시 시도하고, 계속되면 운영 담당자에게 문의해 주세요.',
    );
  }
  if (response.status === 204) return undefined as T;
  if (response.ok && responseType === 'pdf') {
    if (!response.headers.get('Content-Type')?.toLowerCase().startsWith('application/pdf')) {
      throw new ApiError(response.status, 'INVALID_RESPONSE', '올바른 PDF 응답을 받지 못했습니다.');
    }
    return (await response.blob()) as T;
  }
  let result: unknown;
  try {
    result = await response.json();
  } catch {
    if ([502, 503, 504].includes(response.status)) {
      throw new ApiError(
        response.status,
        'SERVICE_UNAVAILABLE',
        '서비스에 연결할 수 없습니다. 잠시 후 다시 시도하고, 계속되면 운영 담당자에게 문의해 주세요.',
      );
    }
    throw new ApiError(
      response.status,
      'INVALID_RESPONSE',
      '인증 서버 연결을 확인해 주세요. 올바른 응답을 받지 못했습니다.',
    );
  }
  if (!response.ok) {
    const error = (
      result as { error?: { code?: string; message?: unknown; fields?: unknown; requestId?: string } } | null
    )?.error;
    const code = error?.code;
    const fields = Array.isArray(error?.fields) ? (error.fields as ApiFieldError[]) : [];
    throw new ApiError(
      response.status,
      code,
      resolveErrorMessage(response.status, code, error?.message, errorMessages),
      error?.requestId,
      fields,
    );
  }
  return result as T;
}
