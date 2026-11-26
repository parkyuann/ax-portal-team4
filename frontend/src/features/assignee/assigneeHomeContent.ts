// 담당자 홈의 공지·프로필·휴무 일정 표시 형식이다. 해당 정보를 주는 API는 아직 없다.
export interface AssigneeHomeContent {
  profile: { team: string; job: string; status: string };
  notifications: { id: string; title: string }[];
  announcement: { title: string; publisher: string; start: string; end: string; body: string };
  courses: { name: string; startDate: string; endDate: string }[];
  schedules: { id: string; kind: 'holiday' | 'leave'; startDate: string; endDate: string; title: string }[];
}
