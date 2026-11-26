import type { CourseTask } from './courseDetailTasks.ts';

// 과정 등록 예시 저장소(sessionStorage)에 보관하는 과정 형식이다.
export interface CourseListRow {
  id: string;
  name: string;
  externalKey: string;
  orgUnitId: string;
  orgUnitName: string;
  startDate: string;
  endDate: string;
  assignees: string[];
  status: 'ONGOING' | 'UPCOMING' | 'ENDED';
  completedTasks: number;
  totalTasks: number;
}

export interface CourseListState {
  query: string;
  orgUnitId?: string;
  assignee?: string;
  year?: string;
  status?: CourseListRow['status'];
  page: number;
}

export type CourseDetailRecord = CourseListRow & {
  capacity: number;
  lengthType: 'LONG' | 'SHORT';
  assignmentGroups: { areaName: string; names: string[] }[];
  oneOffTasks?: CourseTask[];
};
