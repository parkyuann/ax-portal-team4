import type { AuthContext, UserStatus } from './types.ts';
// Vite 개발 서버에서만 사용한다. 권한·세션을 생성하지 않는다.
export function previewContext(state: string): AuthContext | null {
  const statuses: Record<string, UserStatus> = { pending: 'PENDING', rejected: 'REJECTED', active: 'ACTIVE', inactive: 'INACTIVE', unassigned: 'ACTIVE' };
  if (!Object.hasOwn(statuses, state)) return null;
  return { availableBusinesses: [{ id: 'preview-business', name: '사업 1' }], activeBusinessId: 'preview-business', activeRoleAssignmentId: state === 'active' ? 'preview-role' : null, permissions: [], user: {
    id: 'preview-user', name: '예시 사용자', email: 'user@example.com',
    status: statuses[state],
    roles: state === 'active' ? [{ id: 'preview-role', role: 'ASSIGNEE', scopeType: 'ORG_UNIT', scopeId: 'preview-org', businessId: 'preview-business' }] : [],

  }, application: { status: state === 'rejected' ? 'REJECTED' : 'PENDING', orgUnit: { id: 'preview-org', name: '조직 단위 1' }, requestedRole: 'ASSIGNEE', appliedAt: '2026-10-30T09:12:00+09:00', rejectionReason: state === 'rejected' ? '신청한 소속과 계정의 조직 정보가 다릅니다. 소속 조직을 확인해 주세요.' : null, reviewedAt: state === 'rejected' ? '2026-10-30T09:32:00+09:00' : null, version: 1 } };
}
