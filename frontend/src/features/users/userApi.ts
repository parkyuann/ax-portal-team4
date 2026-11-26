import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';
import type { RoleAssignment, UserStatus } from '../auth/types.ts';

// 사용자 조회와 가입 승인·거절. 관리자와 리더 화면이 함께 쓴다.
export interface UserDto {
  id: string;
  name: string;
  email: string;
  status: UserStatus;
  orgUnitId: string | null;
  areaIds: string[];
  roles: RoleAssignment[];
  version: number;
}
export interface ApprovalInput {
  orgUnitId: string | null;
  areaIds: string[];
  roles: { role: 'ASSIGNEE' | 'LEADER'; scopeType: 'ORG_UNIT'; scopeId: string }[];
  version: number;
}
export interface RejectionResult {
  status: 'REJECTED';
  orgUnit: { id: string; name: string } | null;
  areaIds: string[];
  requestedRole: string;
  appliedAt: string;
  reviewedAt: string;
  rejectionReason: string;
  version: number;
}

const id = encodeURIComponent;
export const userApi = {
  users: (
    query: { status?: UserStatus; q?: string; orgUnitId?: string; areaId?: string; page?: number; size?: number },
    signal?: AbortSignal,
  ) => request<Page<UserDto>>('/users?' + queryString(query), { signal }),
  user: (userId: string, signal?: AbortSignal) => request<UserDto>(`/users/${id(userId)}`, { signal }),
  approve: (userId: string, body: ApprovalInput) =>
    request<UserDto>(`/users/${id(userId)}/approve`, { method: 'POST', body }),
  reject: (userId: string, reason: string, version: number) =>
    request<RejectionResult>(`/users/${id(userId)}/reject`, {
      method: 'POST',
      body: { reason: reason.trim(), version },
    }),
};
