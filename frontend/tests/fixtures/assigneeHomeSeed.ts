import type { AssigneeHomeContent } from '../../src/features/assignee/assigneeHomeContent.ts';
// 담당자 홈 화면 테스트용 예시 데이터. 업무 API 응답이나 실제 공지·근태 정보가 아니다.

export const assigneeHomeSeed: AssigneeHomeContent = {
  profile: { team: '조직 단위 1', job: '영역 1 담당자', status: '근무 중' },
  notifications: [
    { id: 'notice-1', title: '11월 업무 안내가 등록되었습니다.' },
    { id: 'notice-2', title: '과정 1의 담당 업무를 확인해 주세요.' },
    { id: 'notice-3', title: '과정 2의 제출 현황을 확인해 주세요.' },
  ],
  announcement: {
    title: '11월 업무 안내',
    publisher: '조직 단위 1',
    start: '2026-10-28',
    end: '2026-11-30',
    body: '예시 공지입니다. 담당 과정의 마감일과 제출 현황을 확인해 주세요.',
  },
  courses: [
    { name: '과정 1', startDate: '2026-10-30', endDate: '2026-11-23' },
    { name: '과정 2', startDate: '2026-10-24', endDate: '2026-11-23' },
    { name: '과정 3', startDate: '2026-10-22', endDate: '2026-12-01' },
  ],
  schedules: [
    { id: 'holiday-1', kind: 'holiday', startDate: '2026-12-25', endDate: '2026-12-25', title: '성탄절' },
    {
      id: 'leave-1',
      kind: 'leave',
      startDate: '2026-12-28',
      endDate: '2026-12-29',
      title: '조직 단위 1 · 예시 사용자',
    },
    { id: 'holiday-2', kind: 'holiday', startDate: '2027-01-01', endDate: '2027-01-01', title: '신정' },
  ],
};
