import type { Application, AuthContext, LoginValues, RoleAssignment } from './types.ts';
import { apiBase, ApiError, request, setCsrfRefresher, setCsrfToken } from '../../shared/api/http.ts';
const base = (import.meta.env?.BASE_URL ?? '/').replace(/\/$/, '');
export const paths = {
  login: `${base}/login`,
  approval: `${base}/approval`,
  workspace: `${base}/workspace`,
  api: apiBase,
};

/** 창으로 돌아올 때 로그인 상태를 다시 확인하는 최소 간격. 짧은 탭 전환마다 서버를 부르지 않는다. */
export const sessionRecheckIntervalMs = 60_000;
export function shouldRecheckSession(lastCheckedAt: number, now = Date.now()) {
  return now - lastCheckedAt >= sessionRecheckIntervalMs;
}

export function shouldShowSessionExpired(hasContext: boolean, code: string | undefined, pathname: string) {
  return hasContext || (code === 'SESSION_EXPIRED' && pathname.replace(/\/$/, '') !== paths.login);
}

export function createAuthPayload(values: LoginValues) {
  return { email: values.email.trim(), name: values.name.trim() };
}

/** 가입(로그인·신청 조회·재신청) 요청에서만 쓰는 문구. 다른 화면은 서버 message를 쓴다. */
const signupErrorMessages: Record<string, string> = {
  VALIDATION_ERROR: '입력값을 확인해 주세요. 선택한 조직으로 신청할 수 있는지 다시 확인해 주세요.',
  VERSION_CONFLICT: '가입 정보가 변경되었습니다. 최신 상태를 확인해 주세요.',
};

export const authApi = {
  async config(signal?: AbortSignal) {
    const config = await request<{ mode: string; csrfToken: string }>('/auth/config', { signal });
    if (config?.mode !== 'DEMO' || typeof config.csrfToken !== 'string' || !config.csrfToken) {
      throw new ApiError(0, 'INVALID_CONFIG', '인증 설정을 확인할 수 없습니다. 관리자에게 문의해 주세요.');
    }
    setCsrfToken(config.csrfToken);
    return config;
  },
  context: (body: { businessId: string; roleAssignmentId: string | null }) =>
    request<AuthContext>('/me/context', { method: 'PATCH', body }),
  me: (signal?: AbortSignal) => request<AuthContext>('/me', { signal }),
  logout: () => request('/auth/logout', { method: 'POST', body: {} }),
  login: (body: LoginValues) =>
    request<AuthContext>('/auth/login', { method: 'POST', body, errorMessages: signupErrorMessages }),
  application: (signal?: AbortSignal) =>
    request<Application>('/me/application', { signal, errorMessages: signupErrorMessages }),
  reapply: (body: { version: number }) =>
    request('/me/application/reapply', { method: 'POST', body, errorMessages: signupErrorMessages }),
};

// 변경 요청에 토큰이 없거나 만료되면 공통 request가 이 함수로 다시 받는다.
setCsrfRefresher(() => authApi.config());

export function getDestination(context: AuthContext | null | undefined) {
  const user = context?.user;
  if (!user || !['PENDING', 'ACTIVE', 'INACTIVE', 'REJECTED'].includes(user.status)) {
    throw new ApiError(0, 'INVALID_USER', '가입 상태를 확인할 수 없습니다. 관리자에게 문의해 주세요.');
  }
  if (user.status === 'ACTIVE' && !activeRole(context)) return 'UNASSIGNED';
  return user.status === 'ACTIVE' ? 'WORKSPACE' : user.status;
}

export async function loginWithApplication(values: LoginValues) {
  await authApi.config();
  const context = await authApi.login(createAuthPayload(values));
  getDestination(context);
  await authApi.config();
  const application = ['PENDING', 'REJECTED'].includes(context.user.status) ? await authApi.application() : null;
  return { context, application };
}

export function rolesForBusiness(context: AuthContext, businessId: string): RoleAssignment[] {
  return (context.user.roles ?? []).filter(
    (role) => role.businessId === businessId || (role.scopeType === 'GLOBAL' && role.businessId === null),
  );
}
export function activeRole(context: AuthContext) {
  if (!context.activeBusinessId || !context.availableBusinesses?.some((b) => b.id === context.activeBusinessId))
    return undefined;
  return rolesForBusiness(context, context.activeBusinessId).find(
    (role) =>
      role.id === context.activeRoleAssignmentId && ['ASSIGNEE', 'LEADER', 'ADMIN', 'VIEWER'].includes(role.role),
  );
}

// 같은 인증 경로에서는 상세·등록·검색 쿼리를 유지한다.
export function getAuthRedirect(context: AuthContext, pathname: string) {
  const target = context.user.status === 'ACTIVE' && activeRole(context) ? paths.workspace : paths.approval;
  return pathname === target ? null : target;
}
