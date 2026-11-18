import type { AccountMenuData } from '../shared/layout/accountTypes.ts';
// Shared menu design examples only; not notification/delegation API responses.
export const accountMenuSeeds: AccountMenuData = {
  organization: '조직 단위 1', job: '업무 담당',
  notifications: [
    { id: 'account-approved', kind: 'approved', title: '업무 1', description: '예시 리더가 완료 내역을 확인했습니다.', time: '11. 17. 09:10', read: false },
    { id: 'account-notice', kind: 'announcement', title: '11월 업무 안내', description: '담당 과정과 업무 일정을 확인해 주세요.', time: '11. 17. 09:00', read: false },
    { id: 'account-delegate', kind: 'delegate', title: '업무 2', description: '예시 담당자의 업무가 대리 배정되었습니다.', time: '11. 16. 15:30', read: false },
    { id: 'account-assigned', kind: 'assigned', title: '업무 3', description: '과정 1 · 마감 11. 20.', time: '11. 16. 14:20', read: true },
  ],
  candidates: [
    { id: 'delegate-example-1', name: '예시 담당자 1', organization: '조직 단위 1', role: '담당자' },
    { id: 'delegate-example-2', name: '예시 담당자 2', organization: '조직 단위 1', role: '담당자' },
  ],
  tasks: [
    { id: 'delegate-task-1', title: '업무 1', dueDate: '2026-11-20' },
    { id: 'delegate-task-2', title: '업무 2', dueDate: '2026-11-19' },
    { id: 'delegate-task-3', title: '업무 3', dueDate: '2026-11-18' },
  ],
};
