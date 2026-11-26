import test from 'node:test';
import assert from 'node:assert/strict';
import { roleName, roleAssignmentLabel } from '../src/features/auth/roleLabels.ts';

test('역할 코드를 사용자용 한글 이름으로 표시한다', () => {
  for (const [role, expected] of [
    ['ASSIGNEE', '담당자'],
    ['LEADER', '리더'],
    ['ADMIN', '관리자'],
    ['VIEWER', '열람 전용'],
  ]) {
    assert.equal(roleName(role), expected);
  }
});

test('역할 배정 표시는 내부 범위 ID를 노출하거나 이름을 추측하지 않는다', () => {
  const leader = { role: 'LEADER', scopeType: 'ORG_UNIT', scopeId: 'private-scope-id' };
  assert.equal(roleAssignmentLabel(leader), '리더 · 조직 단위');
  assert.equal(roleAssignmentLabel({ ...leader, scopeType: 'AREA' }), '리더 · 영역');
  assert.equal(roleAssignmentLabel({ role: 'ADMIN', scopeType: 'GLOBAL', scopeId: null }), '관리자 · 전체');
});
