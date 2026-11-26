export type TaskAction = 'COMPLETE' | 'CANCEL' | 'REVIEW';
export type Tone = 'info' | 'warning' | 'danger' | 'success';
export type ListState = 'ready' | 'loading' | 'error';
export interface TaskEvent {
  id: string;
  actor: { id: string; name: string };
  createdAt: string;
}
export interface TaskLog extends TaskEvent {
  action: TaskAction;
  memo: string | null;
  rawDate: string | null;
  dueDate: string | null;
  reviewedAt: string | null;
}
export interface Deadline {
  baseDate?: string | null;
  rawDate?: string | null;
  dueDate: string | null;
}
export interface Task extends Deadline {
  id: string;
  title: string;
  course: string;
  courseId?: string;
  area: string;
  status: string;
  tone?: Tone;
  overdue?: boolean;
  shiftReason?: string;
  offset?: number;
  description?: string;
  assigneeName?: string;
  delegate?: string;
  needsReview?: boolean;
  reviewedAt?: string | null;
  permissions?: { canComplete?: boolean; canCancel?: boolean; canReview?: boolean };
  logs?: TaskLog[];
  scheduleChange?: { previousDueDate: string | null; latestDeadline: Deadline };
  resumeStatus?: string;
  resumeTone?: Tone;
  documentId?: string | null;
  relatedDocument?: { id: string; title: string; sourceType: 'FILE' | 'LINK' };
}
export type TaskMutation = (task: Task, memo: string) => void | Promise<void>;
export interface TaskListProps {
  tasks: Task[];
  state?: ListState;
  onRetry?: () => void;
}
