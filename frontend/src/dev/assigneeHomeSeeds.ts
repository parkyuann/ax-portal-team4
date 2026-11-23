import type { Task } from '../features/tasks/types.ts';
// 담당자 홈의 화면 검증용 데이터. 업무 API 응답이나 실제 공지·근태 정보가 아니다.
export interface AssigneeHomeContent {
  profile: { team: string; job: string; status: string };
  notifications: { id: string; title: string }[];
  announcement: { title: string; publisher: string; start: string; end: string; body: string };
  courses: { name: string; startDate: string; endDate: string }[];
  schedules: { id: string; kind: 'holiday' | 'leave'; startDate: string; endDate: string; title: string }[];
}

export const assigneeHomeSeed: AssigneeHomeContent = {
  profile: { team: '조직 단위 1', job: '영역 1 담당자', status: '근무 중' },
  notifications: [
    { id: 'notice-1', title: '11월 업무 안내가 등록되었습니다.' },
    { id: 'notice-2', title: '과정 1의 담당 업무를 확인해 주세요.' },
    { id: 'notice-3', title: '과정 2의 제출 현황을 확인해 주세요.' },
  ],
  announcement: { title: '11월 업무 안내', publisher: '조직 단위 1', start: '2026-10-28', end: '2026-11-30', body: '예시 공지입니다. 담당 과정의 마감일과 제출 현황을 확인해 주세요.' },
  courses: [
    { name: '과정 1', startDate: '2026-10-30', endDate: '2026-11-23' },
    { name: '과정 2', startDate: '2026-10-24', endDate: '2026-11-23' },
    { name: '과정 3', startDate: '2026-10-22', endDate: '2026-12-01' },
  ],
  schedules: [
    { id: 'holiday-1', kind: 'holiday', startDate: '2026-12-25', endDate: '2026-12-25', title: '성탄절' },
    { id: 'leave-1', kind: 'leave', startDate: '2026-12-28', endDate: '2026-12-29', title: '조직 단위 1 · 예시 사용자' },
    { id: 'holiday-2', kind: 'holiday', startDate: '2027-01-01', endDate: '2027-01-01', title: '신정' },
  ],
};

// 날짜가 바뀌어도 오늘 마감 → 완료 → 취소를 화면에서 검증할 수 있는 목업.
// 서버의 영업일 마감 계산을 재현하거나 대체하지 않는다.
export function assigneeTodayTasks(today: string): Task[] {
  return [
    { id: 'home-today-1', title: '업무 9', course: '과정 1' },
    { id: 'home-today-2', title: '업무 10', course: '과정 2' },
    { id: 'home-today-3', title: '업무 11', course: '과정 3' },
  ].map(task => ({ ...task, area: '영역 1', status: '진행 중', dueDate: today, rawDate: today,
    baseDate: today, offset: 0, needsReview: true, assigneeName: '예시 사용자 · 조직 단위 1' }));
}
