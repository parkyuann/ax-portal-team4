import type { AssigneeCourse, AssigneeHomeSummary } from './assigneeApi.ts';
import { isCompleted } from '../tasks/taskStatus.ts';
import { useState } from 'react';
import type { ReactNode } from 'react';
import { Button, Modal, Progress } from 'antd';
import type { Task, TaskMutation } from '../tasks/types.ts';
import type { AssigneeHomeContent } from './assigneeHomeContent.ts';
import { taskOverview } from '../tasks/taskOverview.ts';
import { compareTaskDueDates } from '../tasks/taskDates.ts';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { FeedbackState, useDesignSystem } from '../../shared/design-system/index.ts';
import { AssigneeSubmissions } from './AssigneeSubmissions.tsx';
import { AssigneePriorityTasks } from './AssigneePriorityTasks.tsx';
import { AssigneeSchedule } from './AssigneeSchedule.tsx';
import { courseCalendar } from './courseCalendar.ts';
import { AssigneeCourseTaskRows } from './AssigneeCourseDetail.tsx';
import lionFace from '../../shared/layout/assets/lion-face.png';
import megaphone from '../../shared/layout/assets/megaphone.svg';
import arrowRight from '../../shared/layout/assets/arrow-right.svg';
import taskChevron from '../tasks/assets/task-chevron.svg';

const panel = 'min-w-0 rounded-(--ds-radius-card) bg-(--ds-workspaceSurface) shadow-(--ds-shadow)';
export function AssigneeHome({
  tasks,
  today,
  todayTasks,
  userName,
  content,
  courses,
  schedules,
  onNavigate,
  onComplete,
  onCancelComplete,
  onOpenTask,
  renderCourse,
  homeSummary,
}: {
  tasks: Task[];
  today: string;
  todayTasks?: Task[];
  userName: string;
  content?: AssigneeHomeContent;
  courses?: AssigneeCourse[];
  schedules?: AssigneeHomeContent['schedules'];
  onNavigate: (menu: string) => void;
  onComplete?: TaskMutation;
  onCancelComplete?: TaskMutation;
  onOpenTask?: (id: string) => void;
  renderCourse?: (courseId: string) => ReactNode;
  homeSummary?: AssigneeHomeSummary;
}) {
  const { getContainer } = useDesignSystem();
  const announcement = content?.announcement;
  const profile = content?.profile;
  const data = tasks;
  const summary = taskOverview(data, today);
  const [detailId, setDetailId] = useState<string | null>(null);
  const [course, setCourse] = useState<string | null>(null);
  const [announcementOpen, setAnnouncementOpen] = useState(false);
  const [progressIndex, setProgressIndex] = useState(0);
  const courseLabels = new Map(courses?.map((item) => [item.id, item.name]));
  for (const task of data) {
    if (task.courseId && !courseLabels.has(task.courseId)) courseLabels.set(task.courseId, task.course);
  }
  const courseRows = homeSummary
    ? homeSummary.courses.map(({ id, name, total, done }) => ({ id, name, total, completed: done }))
    : courses
      ? [...courseLabels].map(([id, name]) => {
          const rows = data.filter((task) => task.courseId === id);
          return { id, name, total: rows.length, completed: rows.filter(isCompleted).length };
        })
      : summary.courses.map((item) => ({ ...item, id: item.name }));
  const activeProgress = courseRows.length ? progressIndex % courseRows.length : 0;
  const moveProgress = (step: number) =>
    setProgressIndex((current) => (current + step + courseRows.length) % courseRows.length);
  const courseName = courseRows.find((item) => item.id === course)?.name;
  const overdue = homeSummary?.counts.overdue ?? summary.overdue;
  const priorityTasks = (todayTasks ?? data.filter((task) => task.dueDate === today && !isCompleted(task)))
    .slice()
    .sort((a, b) => compareTaskDueDates(a, b, true));
  const rangeDate = (date: string) => `${date.slice(5, 7)}. ${date.slice(8)}.`;

  return (
    <div className="grid gap-7 max-sm:gap-3">
      {announcement && (
        <section
          aria-label="기간 공지"
          className="flex min-h-[62px] flex-wrap items-center justify-between gap-3 rounded-md bg-(--ds-brandTintOnPage) p-3.5 shadow-(--ds-shadow)"
        >
          <div className="flex min-w-0 flex-wrap items-center gap-3 max-sm:gap-2">
            <img src={megaphone} alt="" />
            <strong className="text-[15px] max-sm:text-xs">{announcement.title}</strong>
            <span className="text-sm text-(--ds-muted)">
              {announcement.publisher} · {rangeDate(announcement.start)} ~ {rangeDate(announcement.end)}
            </span>
          </div>
          <button
            type="button"
            onClick={() => setAnnouncementOpen(true)}
            className="flex shrink-0 items-center gap-1 border-0 bg-transparent p-0 text-sm font-semibold text-(--ds-link)"
          >
            공지 보기
            <img src={arrowRight} alt="" />
          </button>
        </section>
      )}
      <div className="grid grid-cols-[minmax(0,373fr)_minmax(0,1308fr)] items-start gap-[30px] max-[1100px]:grid-cols-1 sm:max-[1100px]:grid-cols-[minmax(0,42fr)_minmax(0,58fr)] max-[1100px]:gap-4 max-sm:gap-3">
        <aside className="grid min-w-0 gap-5 max-[1100px]:gap-4 sm:max-[1100px]:row-span-2 max-sm:contents">
          <section
            className={`${panel} overflow-hidden text-center max-sm:grid max-sm:grid-cols-[64px_minmax(0,1fr)] max-sm:items-center max-sm:border-t-4 max-sm:border-t-(--ds-brand)`}
            aria-label="내 과정"
          >
            <div className="relative h-[86px] bg-(--ds-brand) max-sm:h-16 max-sm:bg-transparent">
              <span className="absolute top-6 left-1/2 flex h-[102px] w-[104px] -translate-x-1/2 items-center justify-center overflow-hidden rounded-full bg-(--ds-workspaceSurface) max-sm:top-1 max-sm:size-14">
                <span className="relative h-[70px] w-[72px] overflow-hidden max-sm:size-11">
                  <img
                    src={lionFace}
                    alt=""
                    className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none"
                  />
                </span>
              </span>
            </div>
            <div className="pt-[49px] pb-[27px] max-sm:py-2 max-sm:pr-3 max-sm:text-left">
              <div className="flex min-h-6 flex-wrap items-center justify-center gap-1 max-sm:justify-start">
                <strong className="text-base">{userName}</strong>
                {profile && (
                  <span className="ds-status rounded bg-(--ds-infoBg) px-2 py-[3px] text-xs font-bold text-(--ds-info)">
                    {profile.status}
                  </span>
                )}
              </div>
              {profile && (
                <p className="mt-3! text-[13px] text-(--ds-muted) max-sm:mt-0! max-sm:text-[11px]">
                  {profile.team} · {profile.job}
                </p>
              )}
              <details className="relative mx-auto mt-5 w-[calc(100%-84px)] max-[1400px]:w-[calc(100%-40px)] max-sm:mt-2 max-sm:w-full">
                <summary className="flex min-h-12 cursor-pointer list-none items-center justify-between gap-3 rounded-md border border-solid border-(--ds-border) px-3 text-sm [&::-webkit-details-marker]:hidden">
                  <span className="text-(--ds-secondary)">담당 과정</span>
                  <strong>{courseRows.length}개⌄</strong>
                </summary>
                <div className="mt-2 grid gap-1 rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-2 text-left">
                  {courseRows.length ? (
                    courseRows.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => setCourse(item.id)}
                        className="rounded border-0 bg-transparent p-2 text-left text-sm text-(--ds-text) hover:bg-(--ds-subtle)"
                      >
                        {item.name}
                      </button>
                    ))
                  ) : (
                    <p className="p-2 text-xs text-(--ds-secondary)">배정된 과정이 없습니다.</p>
                  )}
                </div>
              </details>
            </div>
          </section>
          {overdue > 0 && (
            <div className="min-h-20 rounded-lg bg-(--ds-brandTintOnPage) px-5 py-4">
              <strong className="text-[15px] text-(--ds-danger)">확인 필요</strong>
              <p className="mt-1 text-sm break-keep">마감 기한이 지난 업무가 {overdue}건 있습니다.</p>
            </div>
          )}
          <div className="max-sm:order-4">
            <AssigneeSubmissions tasks={data} onViewCompleted={() => onNavigate('completed')} />
          </div>
        </aside>
        <div className="grid min-w-0 gap-5 max-[1100px]:contents">
          <section
            className={`${panel} min-w-0 p-6 sm:max-[1100px]:col-start-2 sm:max-[1100px]:row-start-1 max-sm:order-3 max-sm:p-5`}
            aria-labelledby="assignee-progress-title"
          >
            <h2 id="assignee-progress-title" className="m-0 text-lg leading-[27px] font-bold">
              과정별 진행률
            </h2>
            {courseRows.length ? (
              <div className="relative">
                <div
                  aria-label="과정별 진행률 목록"
                  className="mt-3 grid min-w-0 sm:max-[1100px]:px-7 grid-cols-[repeat(auto-fit,minmax(min(100%,220px),1fr))] gap-3 max-sm:flex max-sm:snap-x max-sm:overflow-x-auto max-sm:pb-2"
                >
                  {courseRows.map((item, index) => {
                    const dates =
                      courses?.find((candidate) => candidate.id === item.id) ??
                      content?.courses.find((candidate) => candidate.name === item.name);
                    const calendar = dates ? courseCalendar(dates.startDate, dates.endDate, today) : null;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => setCourse(item.id)}
                        className={`${index === activeProgress ? '' : 'sm:max-[1100px]:hidden'} flex min-h-[240px] min-w-0 flex-col items-center gap-3 max-sm:min-h-[220px] max-sm:shrink-0 max-sm:snap-start rounded-lg border border-solid border-(--ds-border) bg-transparent px-3 py-4 text-(--ds-text) hover:bg-(--ds-subtle) sm:max-[1100px]:border-transparent ${courseRows.length > 1 ? 'max-sm:basis-[88%]' : 'max-sm:basis-full'}`}
                      >
                        <strong className="w-full min-w-0 shrink-0 break-keep wrap-anywhere text-sm leading-[21px] max-[1100px]:w-auto max-[1100px]:max-w-full max-[1100px]:rounded-full max-[1100px]:border max-[1100px]:border-(--ds-brand) max-[1100px]:bg-(--ds-brandTintOnSurface) max-[1100px]:px-4 max-[1100px]:py-1 max-[1100px]:text-xs max-sm:leading-5">
                          {item.name}
                        </strong>
                        <div className="relative shrink-0">
                          <Progress
                            type="circle"
                            size={110}
                            percent={item.total ? Math.round((item.completed / item.total) * 100) : 0}
                            strokeWidth={12}
                            strokeColor="var(--ds-chartAccent)"
                            railColor="var(--ds-track)"
                            format={(percent) => (
                              <span className="flex flex-col items-center">
                                <strong className="text-xl leading-6">{percent}%</strong>
                                <span className="mt-1 text-[10px] leading-[14px] text-(--ds-muted)">완료</span>
                              </span>
                            )}
                          />
                        </div>
                        <span className="mt-auto flex w-full justify-around border-0 border-t border-solid border-(--ds-border) pt-2.5 text-xs text-(--ds-muted)">
                          <span>
                            지난 날<br />
                            <strong className="mt-0.5 block text-[15px] text-(--ds-text)">
                              {calendar ? `${calendar.elapsed}일` : '정보 없음'}
                            </strong>
                          </span>
                          <span>
                            남은 날<br />
                            <strong className="mt-0.5 block text-[15px] text-(--ds-link)">
                              {calendar ? `${calendar.remaining}일` : '정보 없음'}
                            </strong>
                          </span>
                        </span>
                      </button>
                    );
                  })}
                </div>
                {courseRows.length > 1 && (
                  <div className="hidden sm:max-[1100px]:contents">
                    <button
                      type="button"
                      aria-label="이전 과정 진행률"
                      onClick={() => moveProgress(-1)}
                      className="absolute top-1/2 -left-3 flex size-10 -translate-y-1/2 cursor-pointer items-center justify-center rounded-full border-0 bg-transparent p-0 hover:bg-(--ds-subtle)"
                    >
                      <img src={taskChevron} alt="" className="size-5 rotate-180 [[data-theme=dark]_&]:invert" />
                    </button>
                    <button
                      type="button"
                      aria-label="다음 과정 진행률"
                      onClick={() => moveProgress(1)}
                      className="absolute top-1/2 -right-3 flex size-10 -translate-y-1/2 cursor-pointer items-center justify-center rounded-full border-0 bg-transparent p-0 hover:bg-(--ds-subtle)"
                    >
                      <img src={taskChevron} alt="" className="size-5 [[data-theme=dark]_&]:invert" />
                    </button>
                    <p aria-live="polite" className="mt-2 mb-0 text-center text-xs text-(--ds-muted)">
                      {activeProgress + 1} / {courseRows.length}
                    </p>
                  </div>
                )}
              </div>
            ) : (
              <FeedbackState state="empty" description="배정된 과정이 없습니다." />
            )}
          </section>
          <div className="grid grid-cols-[minmax(0,571fr)_minmax(0,709fr)] gap-7 max-[1400px]:grid-cols-1 max-[1100px]:contents">
            <AssigneePriorityTasks
              tasks={priorityTasks}
              onComplete={onComplete}
              onOpenTask={onOpenTask}
              onViewAll={() => onNavigate('tasks')}
            />
            <AssigneeSchedule today={today} schedules={schedules ?? content?.schedules ?? []} />
          </div>
          {course && (
            <section
              className={`${panel} p-6 sm:max-[1100px]:col-span-2 max-sm:order-6 max-sm:p-4`}
              aria-label={`${courseName} 업무`}
            >
              <header className="mb-3 flex items-center justify-between gap-3">
                <h2 className="m-0 text-lg font-bold">{courseName}</h2>
                <Button onClick={() => setCourse(null)}>접기</Button>
              </header>
              {renderCourse ? (
                renderCourse(course)
              ) : (
                <AssigneeCourseTaskRows
                  tasks={data
                    .filter((task) => (task.courseId ?? task.course) === course)
                    .sort((a, b) => compareTaskDueDates(a, b, true))}
                  onOpenTask={onOpenTask ?? setDetailId}
                />
              )}
            </section>
          )}
        </div>
      </div>
      {announcement && (
        <Modal
          title={announcement.title}
          open={announcementOpen}
          onCancel={() => setAnnouncementOpen(false)}
          footer={<Button onClick={() => setAnnouncementOpen(false)}>닫기</Button>}
          getContainer={getContainer}
        >
          <p className="mb-4 text-sm text-(--ds-secondary)">
            {announcement.publisher} · {rangeDate(announcement.start)} ~ {rangeDate(announcement.end)}
          </p>
          <p>{announcement.body}</p>
        </Modal>
      )}
      <TaskDetailDialog
        assignee
        task={data.find((task) => task.id === detailId)}
        onClose={() => setDetailId(null)}
        onComplete={onComplete}
        onCancelComplete={onCancelComplete}
      />
    </div>
  );
}
