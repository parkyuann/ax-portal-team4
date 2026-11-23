import { isCompleted } from '../tasks/taskStatus.ts';
import { useState } from 'react';
import { Button, Modal, Progress } from 'antd';
import type { Task, TaskMutation } from '../tasks/types.ts';
import type { AssigneeHomeContent } from '../../dev/assigneeHomeSeeds.ts';
import { taskOverview } from '../tasks/taskOverview.ts';
import { compareTaskDueDates, formatTaskDate } from '../tasks/taskDates.ts';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { FeedbackState, StatusTag, useDesignSystem } from '../../shared/design-system/index.ts';
import { usePreviewLoadState } from '../../dev/usePreviewLoadState.ts';
import { AssigneeSubmissions } from './AssigneeSubmissions.tsx';
import { AssigneePriorityTasks } from './AssigneePriorityTasks.tsx';
import { AssigneeSchedule } from './AssigneeSchedule.tsx';
import { courseCalendar } from './courseCalendar.ts';
import lionFace from '../../shared/layout/assets/lion-face.png';
import megaphone from '../../shared/layout/assets/megaphone.svg';
import arrowRight from '../../shared/layout/assets/arrow-right.svg';

const panel = 'min-w-0 rounded-(--ds-radius-card) bg-(--ds-overlay) shadow-(--ds-shadow)';
const row = 'flex w-full items-center justify-between gap-3 border-0 border-t border-solid border-(--ds-border) bg-transparent p-3 text-left text-(--ds-text) hover:bg-(--ds-subtle)';

export function AssigneeHome({ tasks, today, userName, content, onNavigate, onComplete, onCancelComplete }: {
  tasks: Task[]; today: string; userName: string; content: AssigneeHomeContent; onNavigate: (menu: string) => void;
  onComplete: TaskMutation; onCancelComplete: TaskMutation;
}) {
  const { getContainer } = useDesignSystem();
  const { scenario, retry } = usePreviewLoadState('homeState');
  const data = scenario === 'empty' ? [] : tasks;
  const summary = taskOverview(data, today);
  const [detailId, setDetailId] = useState<string | null>(null);
  const [course, setCourse] = useState<string | null>(null);
  const [announcementOpen, setAnnouncementOpen] = useState(false);
  const courseTasks = data.filter(task => task.course === course).sort((a, b) => compareTaskDueDates(a, b, true));
  const todayTasks = data.filter(task => task.dueDate === today && !isCompleted(task)).sort((a, b) => compareTaskDueDates(a, b, true));
  const rangeDate = (date: string) => `${date.slice(5, 7)}. ${date.slice(8)}.`;

  if (scenario === 'loading') return <FeedbackState state="loading" title="담당자 홈을 불러오는 중입니다." />;
  if (scenario === 'error') return <FeedbackState state="error" title="담당자 홈을 불러오지 못했습니다." onRetry={retry} />;
  return <div className="grid gap-7">
    <section aria-label="기간 공지" className="flex min-h-[62px] flex-wrap items-center justify-between gap-3 rounded-md bg-(--ds-brandTint) p-3.5 shadow-(--ds-shadow)">
      <div className="flex min-w-0 flex-wrap items-center gap-3"><img src={megaphone} alt="" /><strong className="text-[15px]">{content.announcement.title}</strong><span className="text-sm text-(--ds-muted)">{content.announcement.publisher} · {rangeDate(content.announcement.start)} ~ {rangeDate(content.announcement.end)}</span></div><button type="button" onClick={() => setAnnouncementOpen(true)} className="flex shrink-0 items-center gap-1 border-0 bg-transparent p-0 text-sm font-semibold text-(--ds-link)">공지 보기<img src={arrowRight} alt="" /></button>
    </section>
    <div className="grid grid-cols-[minmax(0,373fr)_minmax(0,1308fr)] items-start gap-[30px] max-[1100px]:grid-cols-1">
      <aside className="grid min-w-0 gap-5">
        <section className={`${panel} overflow-hidden text-center`} aria-label="내 과정">
          <div className="relative h-[86px] bg-(--ds-brand)"><span className="absolute top-6 left-1/2 flex h-[102px] w-[104px] -translate-x-1/2 items-center justify-center overflow-hidden rounded-full bg-(--ds-overlay)"><span className="relative h-[70px] w-[72px] overflow-hidden"><img src={lionFace} alt="" className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none" /></span></span></div>
          <div className="pt-[49px] pb-[27px]"><div className="flex h-6 items-center justify-center gap-1"><strong className="text-base">{userName}</strong><span className="rounded bg-(--ds-infoBg) px-2 py-[3px] text-xs font-bold text-(--ds-info)">{content.profile.status}</span></div><p className="mt-3! h-5 text-[13px] text-(--ds-muted)">{content.profile.team} · {content.profile.job}</p>
            <details className="relative mx-auto mt-5 w-[calc(100%-84px)] max-[1400px]:w-[calc(100%-40px)]"><summary className="flex min-h-12 cursor-pointer list-none items-center justify-between gap-3 rounded-md border border-solid border-(--ds-border) px-3 text-sm [&::-webkit-details-marker]:hidden"><span className="text-(--ds-secondary)">담당 과정</span><strong>{summary.courses.length}개⌄</strong></summary><div className="mt-2 grid gap-1 rounded-md border border-solid border-(--ds-border) bg-(--ds-overlay) p-2 text-left">{summary.courses.length ? summary.courses.map(item => <button key={item.name} type="button" onClick={() => setCourse(item.name)} className="rounded border-0 bg-transparent p-2 text-left text-sm text-(--ds-text) hover:bg-(--ds-subtle)">{item.name}</button>) : <p className="p-2 text-xs text-(--ds-secondary)">배정된 과정이 없습니다.</p>}</div></details>
          </div>
        </section>
        {summary.overdue > 0 && <div className="min-h-20 rounded-lg bg-(--ds-brandTint) px-5 py-4"><strong className="text-[15px] text-(--ds-danger)">확인 필요</strong><p className="mt-1 text-sm">마감 기한이 지난 업무가 {summary.overdue}건 있습니다.</p></div>}
        <AssigneeSubmissions tasks={data} onViewCompleted={() => onNavigate('completed')} />
      </aside>
      <div className="grid min-w-0 gap-5">
        <section className={`${panel} p-6`} aria-labelledby="assignee-progress-title"><h2 id="assignee-progress-title" className="m-0 text-lg leading-[27px] font-bold">과정별 진행률</h2>
          {summary.courses.length ? <div className="mt-3 grid grid-cols-[repeat(auto-fit,minmax(min(100%,220px),1fr))] gap-3">{summary.courses.map(item => {
            const dates = content.courses.find(candidate => candidate.name === item.name);
            const calendar = dates ? courseCalendar(dates.startDate, dates.endDate, today) : null;
            return <button key={item.name} type="button" onClick={() => setCourse(item.name)} className="flex h-[240px] min-w-0 flex-col items-center gap-3 rounded-lg border border-solid border-(--ds-border) bg-transparent px-3 py-4 text-(--ds-text) hover:bg-(--ds-subtle)"><strong className="w-full truncate text-sm leading-[21px]">{item.name}</strong><div className="relative"><Progress type="circle" size={110} percent={Math.round(item.completed / item.total * 100)} strokeWidth={12} strokeColor="var(--ds-chartAccent)" railColor="var(--ds-track)" format={percent => <span className="flex flex-col items-center"><strong className="text-xl leading-6">{percent}%</strong><span className="mt-1 text-[10px] leading-[14px] text-(--ds-muted)">완료</span></span>} /></div><span className="mt-auto flex w-full justify-around border-0 border-t border-solid border-(--ds-border) pt-2.5 text-xs text-(--ds-muted)"><span>지난 날<br /><strong className="mt-0.5 block text-[15px] text-(--ds-text)">{calendar ? `${calendar.elapsed}일` : '정보 없음'}</strong></span><span>남은 날<br /><strong className="mt-0.5 block text-[15px] text-(--ds-link)">{calendar ? `${calendar.remaining}일` : '정보 없음'}</strong></span></span></button>;
          })}</div> : <FeedbackState state="empty" description="배정된 과정이 없습니다." />}
        </section>
        <div className="grid grid-cols-[minmax(0,571fr)_minmax(0,709fr)] gap-7 max-[1400px]:grid-cols-1"><AssigneePriorityTasks tasks={todayTasks} onComplete={onComplete} onViewAll={() => onNavigate('tasks')} /><AssigneeSchedule today={today} schedules={scenario === 'empty' ? [] : content.schedules} /></div>
        {course && <section className={`${panel} p-6`} aria-label={`${course} 업무`}><header className="mb-3 flex items-center justify-between gap-3"><h2 className="m-0 text-lg font-bold">{course}</h2><Button onClick={() => setCourse(null)}>접기</Button></header>{courseTasks.map(task => <button key={task.id} className={row} onClick={() => setDetailId(task.id)}><strong className="text-sm">{task.title}</strong><time className={task.overdue ? 'text-(--ds-danger)' : 'text-(--ds-secondary)'} dateTime={task.dueDate ?? undefined}>{formatTaskDate(task.dueDate)}</time><StatusTag tone={task.tone}>{task.status === '승인 대기' ? '리더 확인 대기' : task.status === '완료 · 승인' ? '리더 확인 완료' : task.status}</StatusTag></button>)}</section>}
      </div>
    </div>
    <Modal title={content.announcement.title} open={announcementOpen} onCancel={() => setAnnouncementOpen(false)} footer={<Button onClick={() => setAnnouncementOpen(false)}>닫기</Button>} getContainer={getContainer}><p className="mb-4 text-sm text-(--ds-secondary)">{content.announcement.publisher} · {rangeDate(content.announcement.start)} ~ {rangeDate(content.announcement.end)}</p><p>{content.announcement.body}</p></Modal>
    <TaskDetailDialog task={data.find(task => task.id === detailId)} onClose={() => setDetailId(null)} onComplete={onComplete} onCancelComplete={onCancelComplete} />
  </div>;
}
