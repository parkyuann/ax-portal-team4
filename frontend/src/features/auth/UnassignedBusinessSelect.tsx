import { Select } from 'antd';
import type { AuthContext } from './types.ts';
import { rolesForBusiness } from './authApi.ts';

// 역할이 없는 사업에 들어온 드문 경우에만 쓰므로 로그인 화면 청크와 분리해 받는다(Select가 큼).
export function UnassignedBusinessSelect({
  context,
  busy,
  onContextChange,
}: {
  context: AuthContext;
  busy: boolean;
  onContextChange: (businessId: string, roleAssignmentId: string | null) => void;
}) {
  return (
    <Select
      aria-label="사업 선택"
      value={context.activeBusinessId ?? undefined}
      disabled={busy}
      options={context.availableBusinesses?.map((b) => ({ value: b.id, label: b.name }))}
      onChange={(id) => onContextChange(id, rolesForBusiness(context, id)[0]?.id ?? null)}
    />
  );
}
