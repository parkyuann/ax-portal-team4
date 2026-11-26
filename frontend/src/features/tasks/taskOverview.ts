import type { Task } from './types.ts';
import { isCompleted, isLeaderConfirmed } from './taskStatus.ts';
import { compareTaskDueDates, formatTaskDate } from './taskDates.ts';

export function koreaDate(now = new Date()) {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul' }).format(now);
}

export function taskDeadlineState(task: Task, today: string) {
  if (isCompleted(task)) return 'completed';
  if (formatTaskDate(task.dueDate) === '마감 없음') return 'undated';
  return task.dueDate! < today ? 'overdue' : task.dueDate === today ? 'today' : 'upcoming';
}

// 서버가 계산한 마감일을 사용한다. 이 함수는 영업일 마감을 다시 계산하지 않는다.
export function presentTask(task: Task, today: string): Task {
  const state = taskDeadlineState(task, today);
  if (state === 'completed') return { ...task, overdue: false };
  return {
    ...task,
    overdue: state === 'overdue',
    status: state === 'overdue' ? '마감 지남' : state === 'today' ? '오늘 마감' : '진행 중',
    tone: state === 'overdue' ? 'danger' : state === 'today' ? 'warning' : 'info',
  };
}

export function taskOverview(tasks: Task[], today: string) {
  const active = tasks.filter((task) => !isCompleted(task));
  return {
    total: tasks.length,
    completed: tasks.length - active.length,
    overdue: active.filter((task) => taskDeadlineState(task, today) === 'overdue').length,
    dueToday: active.filter((task) => taskDeadlineState(task, today) === 'today').length,
    pendingReview: tasks.filter((task) => task.status === '승인 대기').length,
    reviewed: tasks.filter(isLeaderConfirmed).length,
    priority: [...active]
      .filter((task) => ['overdue', 'today'].includes(taskDeadlineState(task, today)))
      .sort((a, b) => compareTaskDueDates(a, b, true)),
    courses: [...new Set(tasks.map((task) => task.course))].map((name) => {
      const rows = tasks.filter((task) => task.course === name);
      return { name, total: rows.length, completed: rows.filter(isCompleted).length };
    }),
  };
}

export function deadlineAdjustment(task: Task) {
  if (
    !task.rawDate ||
    !task.dueDate ||
    task.rawDate === task.dueDate ||
    formatTaskDate(task.rawDate) === '마감 없음' ||
    formatTaskDate(task.dueDate) === '마감 없음'
  )
    return null;
  return `원래 기한 ${formatTaskDate(task.rawDate)} → 영업일 마감 ${formatTaskDate(task.dueDate)}${task.shiftReason ? ` · ${task.shiftReason}` : ''}`;
}

/** 할 일 상세의 마감 조정 문구. 당긴 일수가 있으면 사유와 함께 "원래 기한 · 사유 → 직전 영업일로 N일 당김" 형식입니다. */
export function deadlineNotice(task: Task) {
  const adjustment = deadlineAdjustment(task);
  if (!adjustment || !task.rawDate || !task.dueDate) return adjustment;
  const pulledDays = (Date.parse(task.rawDate) - Date.parse(task.dueDate)) / 86_400_000;
  if (!(pulledDays > 0)) return adjustment;
  const reason = task.shiftReason ? `${task.shiftReason} → ` : '';
  return `원래 기한 ${formatTaskDate(task.rawDate).replace('.', '. ').replace('(', '.(')} · ${reason}직전 영업일로 ${pulledDays}일 당김`;
}
