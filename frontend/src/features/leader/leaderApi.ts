import { request } from '../../shared/api/http.ts';
import { queryString } from '../../shared/api/page.ts';

// 리더 홈 집계. 할 일·사용자·기준 목록 API는 각각 taskApi·userApi·lookupApi에 있다.
export interface LeaderCounts {
  total: number;
  done: number;
  overdue: number;
  dueSoon: number;
  awaitingReview: number;
}
export interface CourseProgress {
  courseId: string;
  courseName: string;
  total: number;
  done: number;
  awaitingReview: number;
  progressRate: number;
}
export interface LeaderHomeData {
  counts: LeaderCounts;
  courseProgress: CourseProgress[];
  hasMore: boolean;
  weeklyOverdue: { weekStart: string; weekEnd: string; overdue: number }[];
}

export const leaderApi = {
  home: (
    query: { businessId: string; orgUnitId?: string; areaId?: string; from?: string; to?: string },
    signal?: AbortSignal,
  ) => request<LeaderHomeData>('/home/leader?' + queryString(query), { signal }),
};
