import type { Task } from '../features/tasks/types.ts';

// Neutral design fixtures used only by workspace-preview; never substituted for API errors.
export const leaderPreviewTasks: Task[] = Array.from({ length: 4 }, (_, index) => ({
  id: `AX-2026-${1042 + index}`,
  title: `업무 ${12 + index}`,
  course: `과정 ${index % 3 + 1}`,
  area: `영역 ${index % 2 + 1}`,
  dueDate: '2026-11-17',
  needsReview: true,
  status: '승인 대기',
  permissions: { canReview: true, canComplete: false, canCancel: false },
  logs: [{
    id: `leader-design-complete-${index}`, action: 'COMPLETE',
    actor: { id: `preview-assignee-${index}`, name: `예시 담당자 ${index + 1}` },
    createdAt: `2026-11-17T00:${41 - index * 4}:00Z`,
    memo: '담당 업무의 자료를 대조했습니다. 누락된 항목은 보완하고 최종 자료를 공유 폴더에 반영했습니다.',
    rawDate: '2026-11-17', dueDate: '2026-11-17', reviewedAt: null,
  }],
}));
