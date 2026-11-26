import type { RoleAssignment } from './types.ts';

const roleNames: Record<RoleAssignment['role'], string> = {
  ASSIGNEE: '담당자',
  LEADER: '리더',
  ADMIN: '관리자',
  VIEWER: '열람 전용',
};

export function roleName(role: RoleAssignment['role']) {
  return roleNames[role] ?? '역할 확인 필요';
}

// 응답에 없는 범위 이름이나 내부 ID를 사용자 표시명으로 만들지 않는다.
export function roleAssignmentLabel(assignment: RoleAssignment) {
  const scope = { GLOBAL: '전체', ORG_UNIT: '조직 단위', AREA: '영역' }[assignment.scopeType];
  return `${roleName(assignment.role)} · ${scope}`;
}
