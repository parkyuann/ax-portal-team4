import { roleAssignmentLabel } from '../auth/roleLabels.ts';
import type { AuthContext } from '../auth/types.ts';
import type { Task } from '../tasks/types.ts';
import { AssigneeCourseTasks } from '../assignee/AssigneeCourseTasks.tsx';
import { rolesForBusiness } from '../auth/authApi.ts';
import { WorkspaceLayout } from '../../shared/layout/WorkspaceLayout.tsx';

// 업무 API 연동 전 예시. 조회 컴포넌트에 변경 콜백을 전달하지 않는다.
const tasks: Task[] = [
  {
    id: 'viewer-example',
    title: '예시 업무 1',
    course: '과정 1',
    area: '영역 1',
    status: '진행 중',
    dueDate: null,
    permissions: { canComplete: false, canCancel: false, canReview: false },
  },
];

export function ViewerWorkspacePage({
  context,
  busy,
  onContextChange,
  onLogout,
}: {
  context: AuthContext;
  busy: boolean;
  onContextChange: (businessId: string, roleAssignmentId: string | null) => void;
  onLogout: () => void;
}) {
  return (
    <WorkspaceLayout
      userName={context.user.name}
      userEmail={context.user.email}
      organizationName={context.application?.orgUnit?.name}
      businesses={context.availableBusinesses.map((b) => ({ value: b.id, label: b.name }))}
      businessId={context.activeBusinessId ?? undefined}
      onBusinessChange={busy ? undefined : (id) => onContextChange(id, rolesForBusiness(context, id)[0]?.id ?? null)}
      roles={rolesForBusiness(context, context.activeBusinessId ?? '').map((r) => ({
        value: r.id,
        label: roleAssignmentLabel(r),
      }))}
      roleId={context.activeRoleAssignmentId ?? undefined}
      onRoleChange={busy ? undefined : (id) => onContextChange(context.activeBusinessId!, id)}
      navigationTitle="업무 열람"
      menuItems={[{ key: 'tasks', label: '과정별 할 일' }]}
      activeMenu="tasks"
      title="과정별 할 일"
      description="열람 전용 · 완료 체크, 처리 확인 및 수정은 할 수 없습니다."
      scopeLines={['서버에서 허용한 사업·역할']}
      onLogout={busy ? undefined : onLogout}
    >
      <AssigneeCourseTasks tasks={tasks} />
    </WorkspaceLayout>
  );
}
