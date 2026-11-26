export interface AccountNotification {
  id: string;
  title: string;
  kind?: 'approved' | 'announcement' | 'delegate' | 'assigned';
  description?: string;
  time?: string;
  read?: boolean;
}
export interface DelegationDraft {
  delegateId: string;
  startDate: string;
  endDate: string;
  reason: string;
}
export interface AccountMenuData {
  notifications?: AccountNotification[];
  candidates?: { id: string; name: string; organization: string; role: string }[];
  tasks?: { id: string; title: string; dueDate: string }[];
  organization?: string;
  job?: string;
  lastSlackBatch?: string;
}
export function validateDelegation(draft: DelegationDraft, candidates: { id: string }[]) {
  if (!draft.delegateId || !candidates.some((item) => item.id === draft.delegateId)) return '대리인을 선택해 주세요.';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(draft.startDate) || !/^\d{4}-\d{2}-\d{2}$/.test(draft.endDate))
    return '시작일과 종료일을 입력해 주세요.';
  if (draft.startDate > draft.endDate) return '종료일은 시작일 이후로 지정해 주세요.';
  return null;
}
