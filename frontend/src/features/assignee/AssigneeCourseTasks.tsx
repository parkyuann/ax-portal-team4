import taskEdit from '../tasks/assets/task-edit.svg';
import taskChevron from '../tasks/assets/task-chevron.svg';
import { isProgressStatus, taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task, TaskListProps, TaskMutation } from '../tasks/types.ts';
import { useEffect, useState } from 'react';
import { Button, Card, Input, Pagination, Select, Tabs } from 'antd';
import { DeadlineAdjustmentTooltip } from '../tasks/DeadlineAdjustmentTooltip.tsx';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { isCompleted } from '../tasks/taskStatus.ts';
import { compareTaskDueDates, formatTaskDate } from '../tasks/taskDates.ts';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { taskOverview, koreaDate } from '../tasks/taskOverview.ts';
import { AssigneeSummary } from './AssigneeSummary.tsx';
import searchIcon from '../tasks/assets/task-search.svg';
import { assigneeApi, assigneeTaskView } from './assigneeApi.ts';
import type { AssigneeCourse } from './assigneeApi.ts';
import { type Page } from '../../shared/api/page.ts';
import { type TaskDto } from '../tasks/taskApi.ts';

const pageSize = 5;
const taskViews = ['all', 'active', 'completed'];

function assignment(task: Task) {
  return task.delegate ? `대리: ${task.delegate}` : '본인';
}

interface ServerList {
  businessId: string;
  today: string;
  revision: number;
  counts: Awaited<ReturnType<typeof assigneeApi.taskCounts>>;
  courses: AssigneeCourse[];
  areas: ReadonlyMap<string, string>;
}

export function AssigneeCourseTasks({
  tasks,
  onViewAll,
  onComplete,
  onCancelComplete,
  onOpenTask,
  completedOnly = false,
  state = 'ready',
  onRetry,
  server,
}: TaskListProps & {
  onViewAll?: () => void;
  onComplete?: TaskMutation;
  onCancelComplete?: TaskMutation;
  completedOnly?: boolean;
  onOpenTask?: (id: string) => void;
  server?: ServerList;
}) {
  const [detailId, setDetailId] = useState<string | null>(null);
  const [initialParams] = useState(() => new URLSearchParams(onViewAll ? '' : location.search));
  const [view, setView] = useState(() => {
    const tab = initialParams.get('tab') ?? 'all';
    return taskViews.includes(tab) || (!server && tab === 'delegated') ? tab : 'all';
  });
  const [query, setQuery] = useState(() => (initialParams.get('q') ?? '').slice(0, 200));
  const courseOptions = server
    ? server.courses.map(({ id, name }) => ({ value: id, label: name }))
    : [...new Set(tasks.map((task) => task.course))].map((value) => ({ value, label: value }));
  const areaOptions = [...new Set(tasks.map((task) => task.area))].map((value) => ({ value, label: value }));
  const [courseFilter, setCourseFilter] = useState(
    () =>
      courseOptions.find((option) => [option.value, option.label].includes(initialParams.get('course') ?? ''))?.value,
  );
  const [areaFilter, setAreaFilter] = useState(() =>
    server
      ? undefined
      : areaOptions.find((option) => [option.value, option.label].includes(initialParams.get('area') ?? ''))?.value,
  );
  const [ascending, setAscending] = useState(
    () => initialParams.get('sort') === 'asc' || (Boolean(onOpenTask) && initialParams.get('sort') !== 'desc'),
  );
  const [requestedPage, setPage] = useState(() => {
    const pageNumber = Number(initialParams.get('page'));
    return Number.isSafeInteger(pageNumber) && pageNumber > 0 ? pageNumber : 1;
  });
  const [remote, setRemote] = useState<{ key: string; page?: Page<TaskDto>; failed?: boolean }>();
  const [retry, setRetry] = useState(0);
  const businessId = server?.businessId;
  const revision = server?.revision;
  const status = completedOnly || view === 'completed' ? 'DONE' : view === 'active' ? 'TODO' : undefined;
  const delegatedOnly = !server && !completedOnly && view === 'delegated';
  const requestKey = JSON.stringify([businessId, revision, retry, status, courseFilter, query, requestedPage]);

  useEffect(() => {
    if (!businessId) return;
    const controller = new AbortController();
    const { signal } = controller;
    const timer = setTimeout(() => {
      assigneeApi
        .taskPage(
          businessId,
          {
            page: requestedPage,
            size: pageSize,
            status,
            courseId: courseFilter,
            q: query.trim(),
          },
          signal,
        )
        .then((result) => {
          if (signal.aborted) return;
          const lastPage = Math.max(1, result.totalPages);
          if (requestedPage > lastPage) setPage(lastPage);
          else setRemote({ key: requestKey, page: result });
        })
        .catch(() => {
          if (!signal.aborted) setRemote({ key: requestKey, failed: true });
        });
    }, 200);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [businessId, status, courseFilter, query, requestedPage, requestKey]);

  const result = remote?.key === requestKey ? remote : undefined;
  const delegated = tasks.filter((task) => task.delegate).length;
  const completed = server?.counts.completed ?? tasks.filter(isCompleted).length;
  const total = server?.counts.total ?? tasks.length;
  const tabs = [
    { key: 'all', label: `전체 ${total}` },
    { key: 'active', label: `진행 중 ${total - completed}` },
    { key: 'completed', label: `완료 ${completed}` },
  ];
  if (!server) tabs.push({ key: 'delegated', label: `대리 업무 ${delegated}` });
  const searchLabel = server ? '할 일 검색' : '할 일 또는 과정명 검색';
  const keyword = query.trim().toLocaleLowerCase();
  const visible = onViewAll
    ? tasks
    : tasks.filter((task) => {
        const isComplete = isCompleted(task);
        if (completedOnly && !isComplete) return false;
        if (
          !completedOnly &&
          ((view === 'completed' && !isComplete) ||
            (view === 'active' && isComplete) ||
            (view === 'delegated' && !task.delegate))
        )
          return false;
        if ((courseFilter && task.course !== courseFilter) || (areaFilter && task.area !== areaFilter)) return false;
        return !keyword || [task.title, task.course].some((value) => value.toLocaleLowerCase().includes(keyword));
      });
  const sorted = [...visible].sort((a, b) => compareTaskDueDates(a, b, ascending));
  const page = server ? requestedPage : Math.min(requestedPage, Math.max(1, Math.ceil(sorted.length / pageSize)));
  const start = (page - 1) * pageSize;
  const pageTasks = server
    ? (result?.page?.items ?? []).map((task) => assigneeTaskView({ task, logs: [] }, server.today, server.areas))
    : sorted.slice(start, start + pageSize);
  const filteredTotal = server ? (result?.page?.totalElements ?? 0) : sorted.length;
  const groups = onViewAll
    ? Object.entries(Object.groupBy(sorted, (task) => task.course)).map(
        ([course, rows]) => [course, rows ?? []] as const,
      )
    : [['', pageTasks] as const];

  useEffect(() => {
    if (onViewAll || state !== 'ready') return;
    const url = new URL(location.href);
    const values = {
      tab: completedOnly || view === 'all' ? '' : view,
      q: query,
      course: courseFilter,
      area: server ? undefined : areaFilter,
      sort: server ? '' : ascending ? 'asc' : onOpenTask ? 'desc' : '',
      page: page > 1 ? String(page) : '',
    };
    for (const [key, value] of Object.entries(values)) {
      if (value) url.searchParams.set(key, value);
      else url.searchParams.delete(key);
    }
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [onViewAll, completedOnly, view, query, courseFilter, areaFilter, ascending, page, state, onOpenTask, server]);

  function updateFilter<T>(setValue: (value: T) => void, value: T) {
    setValue(value);
    setPage(1);
  }

  if (state === 'loading') return <FeedbackState state="loading" title="할 일 목록을 불러오는 중입니다." />;
  if (state === 'error')
    return (
      <FeedbackState
        state="error"
        title="할 일 목록을 불러오지 못했습니다."
        description="잠시 후 다시 시도해 주세요."
        onRetry={onRetry}
      />
    );

  return (
    <section
      className="course-tasks [&_h2]:m-0 [&_h2]:text-lg [&_h3]:m-0 [&_h3]:text-sm [&_p]:m-0 mt-5 grid gap-3"
      aria-label={completedOnly ? '완료한 할 일' : '과정별 주요 할 일'}
    >
      {!onViewAll && <AssigneeSummary summary={server?.counts ?? taskOverview(tasks, koreaDate())} />}
      <div
        className={
          onViewAll ? 'grid gap-3' : 'grid gap-0 rounded-(--ds-radius-card) bg-(--ds-workspaceSurface) p-6 max-sm:p-0'
        }
      >
        {onViewAll && (
          <header className="course-tasks-heading [&_.ant-btn-link]:px-0 flex items-center justify-between gap-3">
            <h2>과정별 주요 할 일</h2>
            <Button type="link" onClick={onViewAll}>
              전체 내 할 일 {tasks.length}건 →
            </Button>
          </header>
        )}
        {onViewAll ? (
          <p className="course-tasks-meta text-xs text-(--ds-secondary)">
            전체 목록은 마감일 내림차순 ↓ · 본인 {tasks.length - delegated}건 / 위임받은 업무 {delegated}건
          </p>
        ) : (
          <Card className="course-task-filters border-0! bg-transparent! shadow-none! [&_.ant-card-body]:px-0! [&_.ant-card-body]:pt-0! [&_.ant-card-body]:pb-4!">
            {completedOnly ? (
              <p className="course-tasks-meta text-xs text-(--ds-secondary)">
                완료 제출 {completed}건 · 리더 확인 대기 포함
              </p>
            ) : (
              <Tabs activeKey={view} onChange={(value) => updateFilter(setView, value)} items={tabs} />
            )}
            <div className="course-task-filter-controls [&_.ant-input-affix-wrapper]:w-[min(100%,330px)]! [&_.ant-select]:min-w-27.5 [&_.ant-select]:max-w-full [&_.ant-btn]:ml-auto sm:max-[1100px]:[&_.ant-input-affix-wrapper]:min-w-50 sm:max-[1100px]:[&_.ant-input-affix-wrapper]:flex-1 sm:max-[1100px]:[&_.ant-input-affix-wrapper]:w-auto! flex flex-wrap gap-3 max-sm:gap-2 max-sm:[&_.ant-input-affix-wrapper]:min-w-0 max-sm:[&_.ant-input-affix-wrapper]:flex-1 max-sm:[&_.ant-btn]:min-h-11">
              <Input
                aria-label={searchLabel}
                placeholder={searchLabel}
                value={query}
                maxLength={200}
                onChange={(event) => updateFilter(setQuery, event.target.value)}
                prefix={<img src={searchIcon} alt="" />}
                allowClear
              />
              <Select
                aria-label="과정 필터"
                placeholder="전체 과정"
                allowClear
                value={courseFilter}
                onChange={(value) => updateFilter(setCourseFilter, value)}
                options={courseOptions}
              />
              {!server && (
                <Select
                  aria-label="영역 필터"
                  placeholder="전체 영역"
                  allowClear
                  value={areaFilter}
                  onChange={(value) => updateFilter(setAreaFilter, value)}
                  options={areaOptions}
                />
              )}
              {!server && (
                <Button onClick={() => updateFilter(setAscending, !ascending)}>
                  마감일 {ascending ? '오름차순 ↑' : '내림차순 ↓'}
                </Button>
              )}
            </div>
          </Card>
        )}
        {server && !result ? (
          <FeedbackState state="loading" title="할 일 목록을 불러오는 중입니다." />
        ) : result?.failed ? (
          <FeedbackState
            state="error"
            title="할 일 목록을 불러오지 못했습니다."
            onRetry={() => setRetry((value) => value + 1)}
          />
        ) : (onViewAll ? visible.length : pageTasks.length) ? (
          groups.map(([course, rows]) => {
            const proxyCount = rows.filter((task) => task.delegate).length;
            return (
              <Card
                key={course}
                className="course-task-group overflow-hidden rounded-(--ds-radius-control) bg-(--ds-workspaceSurface) [&_.ant-card-body]:p-0!"
              >
                {course && (
                  <div className="course-task-group-heading flex items-center justify-between gap-3 px-4 py-3">
                    <h3>{course}</h3>
                    <span className="course-tasks-meta text-xs text-(--ds-secondary)">
                      본인 {rows.length - proxyCount}
                      {proxyCount > 0 && ` · 대리 ${proxyCount}`}
                    </span>
                  </div>
                )}
                {!onViewAll && (
                  <div className="grid grid-cols-[minmax(0,3fr)_1fr_1fr_1fr_1fr_20px] gap-3 rounded-t-lg bg-(--ds-brandTintOnSurface) px-6 py-3 text-xs text-(--ds-secondary) max-[800px]:grid-cols-[minmax(0,1fr)_minmax(60px,18%)_minmax(66px,17%)_12px] max-[800px]:gap-2 max-[800px]:px-3">
                    <span>할 일 / 과정</span>
                    <span className="max-[800px]:hidden">영역</span>
                    <span>마감일</span>
                    <span>완료 상태</span>
                    <span className="max-[800px]:hidden">담당 구분</span>
                    <span />
                  </div>
                )}
                {rows.map((task) => (
                  <div
                    className="course-task-row relative grid min-h-16.25 w-full grid-cols-[minmax(0,3fr)_1fr_1fr_1fr_1fr_20px] [&_.ds-status]:justify-self-start items-center gap-3 border-0 border-t border-solid border-(--ds-border) bg-transparent px-4 py-3 text-left text-(--ds-text) first:border-t-0 hover:bg-(--ds-subtle) focus-visible:outline-offset-[-3px] [&_strong]:block [&_.course-tasks-meta]:block [&_time]:whitespace-nowrap [&_time]:text-xs max-[800px]:grid-cols-[minmax(0,1fr)_minmax(60px,18%)_minmax(66px,17%)_12px] max-[800px]:gap-2 max-[800px]:px-3 max-[800px]:[&_.task-area]:hidden max-[800px]:[&_.task-assignment]:hidden"
                    key={task.id}
                  >
                    <button
                      type="button"
                      aria-label={task.title}
                      className="absolute inset-0 w-full rounded border-0 bg-transparent p-0"
                      onClick={() => (onOpenTask ?? setDetailId)(task.id)}
                    />
                    <span className="flex min-w-0 items-center gap-3">
                      <img className="max-sm:hidden!" src={taskEdit} alt="" />
                      <span>
                        <strong>{task.title}</strong>
                        <span className="course-tasks-meta text-xs text-(--ds-secondary)">{task.course}</span>
                      </span>
                    </span>
                    <span className="task-area text-xs text-(--ds-secondary)">{task.area}</span>
                    {task.dueDate ? (
                      <time className={task.overdue ? 'text-(--ds-danger)' : undefined} dateTime={task.dueDate}>
                        {formatTaskDate(task.dueDate)}
                      </time>
                    ) : (
                      <span className="course-tasks-meta text-xs text-(--ds-secondary)">마감 없음</span>
                    )}
                    <span className="flex min-w-0 items-center gap-1 max-[800px]:flex-wrap">
                      <StatusTag
                        lightProgress={isProgressStatus(task.status)}
                        tone={task.tone}
                        todayDeadline={task.status === '오늘 마감'}
                      >
                        {taskStatusLabel(task.status)}
                      </StatusTag>
                      <DeadlineAdjustmentTooltip task={task} />
                    </span>
                    <span className="task-assignment text-xs text-(--ds-secondary)">{assignment(task)}</span>
                    <img src={taskChevron} alt="" />
                  </div>
                ))}
                {!onViewAll && (
                  <div className="flex flex-wrap items-center justify-between gap-2 border-0 border-t border-solid border-(--ds-border) px-4 py-3">
                    <span className="course-tasks-meta text-xs text-(--ds-secondary)" role="status">
                      전체 {filteredTotal}건 중 {start + 1}–{start + pageTasks.length}건
                    </span>
                    <Pagination
                      size="small"
                      current={page}
                      pageSize={pageSize}
                      total={filteredTotal}
                      onChange={setPage}
                      showSizeChanger={false}
                    />
                  </div>
                )}
              </Card>
            );
          })
        ) : (
          <FeedbackState
            state="empty"
            description={
              delegatedOnly
                ? '표시할 대리 업무가 없습니다.'
                : completedOnly && !completed
                  ? '완료 제출한 업무가 없습니다.'
                  : total
                    ? '검색·필터 조건에 맞는 할 일이 없습니다.'
                    : '표시할 할 일이 없습니다.'
            }
          />
        )}
      </div>
      <TaskDetailDialog
        assignee
        task={tasks.find((task) => task.id === detailId)}
        onClose={() => setDetailId(null)}
        onComplete={onComplete}
        onCancelComplete={onCancelComplete}
      />
    </section>
  );
}
