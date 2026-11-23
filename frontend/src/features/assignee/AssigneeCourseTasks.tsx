import taskEdit from '../tasks/assets/task-edit.svg';
import taskChevron from '../tasks/assets/task-chevron.svg';
import { taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task, TaskListProps, TaskMutation } from '../tasks/types.ts';
import { useEffect, useState } from 'react';
import { Button, Card, Input, Pagination, Select, Tabs } from 'antd';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { isCompleted } from '../tasks/taskStatus.ts';
import { compareTaskDueDates, formatTaskDate } from '../tasks/taskDates.ts';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { taskOverview, koreaDate, deadlineAdjustment } from '../tasks/taskOverview.ts';
import { AssigneeSummary } from './AssigneeSummary.tsx';
import searchIcon from '../tasks/assets/task-search.svg';

const pageSize = 5;
const taskViews = ['all', 'active', 'completed', 'delegated'];

function assignment(task: Task) {
  return task.delegate ? `대리: ${task.delegate}` : '본인';
}

export function AssigneeCourseTasks({ tasks, onViewAll, onComplete, onCancelComplete, completedOnly = false, state = 'ready', onRetry }: TaskListProps & { onViewAll?: () => void; onComplete?: TaskMutation; onCancelComplete?: TaskMutation; completedOnly?: boolean }) {
  const [detailId, setDetailId] = useState<string | null>(null);
  const [initialParams] = useState(() => new URLSearchParams(onViewAll ? '' : location.search));
  const [view, setView] = useState(() => taskViews.includes(initialParams.get('tab') ?? '') ? initialParams.get('tab') ?? 'all' : 'all');
  const [query, setQuery] = useState(() => (initialParams.get('q') ?? '').slice(0, 200));
  const [courseFilter, setCourseFilter] = useState(() => tasks.find(task => task.course === initialParams.get('course'))?.course);
  const [areaFilter, setAreaFilter] = useState(() => tasks.find(task => task.area === initialParams.get('area'))?.area);
  const [ascending, setAscending] = useState(() => initialParams.get('sort') === 'asc');
  const [requestedPage, setPage] = useState(() => {
    const pageNumber = Number(initialParams.get('page'));
    return Number.isSafeInteger(pageNumber) && pageNumber > 0 ? pageNumber : 1;
  });
  const delegated = tasks.filter(task => task.delegate).length;
  const completed = tasks.filter(isCompleted).length;
  const tabs = [
    { key: 'all', label: `전체 ${tasks.length}` },
    { key: 'active', label: `진행 중 ${tasks.length - completed}` },
    { key: 'completed', label: `완료 ${completed}` },
    { key: 'delegated', label: `대리 업무 ${delegated}` },
  ];
  const keyword = query.trim().toLocaleLowerCase();
  const visible = onViewAll ? tasks : tasks.filter(task => {
    const isComplete = isCompleted(task);
    if (completedOnly && !isComplete) return false;
    if (!completedOnly && (view === 'completed' && !isComplete || view === 'active' && isComplete || view === 'delegated' && !task.delegate)) return false;
    if (courseFilter && task.course !== courseFilter || areaFilter && task.area !== areaFilter) return false;
    return !keyword || [task.title, task.course].some(value => value.toLocaleLowerCase().includes(keyword));
  });
  const sorted = [...visible].sort((a, b) => compareTaskDueDates(a, b, ascending));
  const page = Math.min(requestedPage, Math.max(1, Math.ceil(sorted.length / pageSize)));
  const start = (page - 1) * pageSize;
  const pageTasks = sorted.slice(start, start + pageSize);
  const groups = onViewAll ? Object.entries(Object.groupBy(sorted, task => task.course)).map(([course, rows]) => [course, rows ?? []] as const) : [['', pageTasks] as const];

  useEffect(() => {
    if (onViewAll || state !== 'ready') return;
    const url = new URL(location.href);
    const values = { tab: completedOnly || view === 'all' ? '' : view, q: query, course: courseFilter, area: areaFilter, sort: ascending ? 'asc' : '', page: page > 1 ? String(page) : '' };
    for (const [key, value] of Object.entries(values)) {
      if (value) url.searchParams.set(key, value);
      else url.searchParams.delete(key);
    }
    if (url.href !== location.href) history.replaceState(history.state, '', url);
  }, [onViewAll, completedOnly, view, query, courseFilter, areaFilter, ascending, page, state]);

  function updateFilter<T>(setValue: (value: T) => void, value: T) {
    setValue(value);
    setPage(1);
  }

  if (state === 'loading') return <FeedbackState state="loading" title="할 일 목록을 불러오는 중입니다." />;
  if (state === 'error') return <FeedbackState state="error" title="할 일 목록을 불러오지 못했습니다." description="잠시 후 다시 시도해 주세요." onRetry={onRetry} />;

  return <section className="course-tasks [&_h2]:m-0 [&_h2]:text-lg [&_h3]:m-0 [&_h3]:text-sm [&_p]:m-0 mt-5 grid gap-3" aria-label={completedOnly ? '완료한 할 일' : '과정별 주요 할 일'}>
    {!onViewAll && <AssigneeSummary summary={taskOverview(tasks, koreaDate())} />}
    <div className={onViewAll ? "grid gap-3" : "grid gap-0 rounded-(--ds-radius-card) bg-(--ds-overlay) p-6"}>
    {onViewAll && <header className="course-tasks-heading [&_.ant-btn-link]:px-0 flex items-center justify-between gap-3">
      <h2>과정별 주요 할 일</h2>
      <Button type="link" onClick={onViewAll}>전체 내 할 일 {tasks.length}건 →</Button>
    </header>}
    {onViewAll ? <p className="course-tasks-meta text-xs text-(--ds-secondary)">전체 목록은 마감일 내림차순 ↓ · 본인 {tasks.length - delegated}건 / 위임받은 업무 {delegated}건</p> :
      <Card className="course-task-filters border-0! bg-transparent! [&_.ant-card-body]:px-0! [&_.ant-card-body]:pt-0! [&_.ant-card-body]:pb-4!">
        {completedOnly ? <p className="course-tasks-meta text-xs text-(--ds-secondary)">완료 제출 {completed}건 · 리더 확인 대기 포함</p> : <Tabs activeKey={view} onChange={value => updateFilter(setView, value)} items={tabs} />}
        <div className="course-task-filter-controls [&_.ant-input-affix-wrapper]:w-[min(100%,330px)]! [&_.ant-select]:min-w-[110px] [&_.ant-select]:max-w-full [&_.ant-btn]:ml-auto flex flex-wrap gap-3">
          <Input aria-label="할 일 또는 과정명 검색" placeholder="할 일 또는 과정명 검색" value={query} maxLength={200} onChange={event => updateFilter(setQuery, event.target.value)} prefix={<img src={searchIcon} alt="" />} allowClear />
          <Select aria-label="과정 필터" placeholder="전체 과정" allowClear value={courseFilter} onChange={value => updateFilter(setCourseFilter, value)} options={[...new Set(tasks.map(task => task.course))].map(value => ({ value, label: value }))} />
          <Select aria-label="영역 필터" placeholder="전체 영역" allowClear value={areaFilter} onChange={value => updateFilter(setAreaFilter, value)} options={[...new Set(tasks.map(task => task.area))].map(value => ({ value, label: value }))} />
          <Button onClick={() => updateFilter(setAscending, !ascending)}>마감일 {ascending ? '오름차순 ↑' : '내림차순 ↓'}</Button>
        </div>
      </Card>}
    {visible.length ? groups.map(([course, rows]) => {
      const proxyCount = rows.filter(task => task.delegate).length;
      return <Card key={course} className="course-task-group overflow-hidden rounded-(--ds-radius-control) bg-(--ds-overlay) [&_.ant-card-body]:p-0!">
        {course && <div className="course-task-group-heading flex items-center justify-between gap-3 px-4 py-3">
          <h3>{course}</h3>
          <span className="course-tasks-meta text-xs text-(--ds-secondary)">본인 {rows.length - proxyCount}{proxyCount > 0 && ` · 대리 ${proxyCount}`}</span>
        </div>}
        {!onViewAll && <div className="grid grid-cols-[minmax(0,3fr)_1fr_1fr_1fr_1fr_20px] gap-3 rounded-t-lg bg-(--ds-primaryBg) px-6 py-3 text-xs text-(--ds-secondary) max-[800px]:hidden"><span>할 일 / 과정</span><span>영역</span><span>마감일</span><span>완료 상태</span><span>담당 구분</span><span /></div>}
        {rows.map(task => <button className="course-task-row grid min-h-[65px] w-full grid-cols-[minmax(0,3fr)_1fr_1fr_1fr_1fr_20px] [&_.ds-status]:justify-self-start items-center gap-3 border-0 border-t border-solid border-(--ds-border) bg-transparent px-4 py-3 text-left text-(--ds-text) first:border-t-0 hover:bg-(--ds-subtle) focus-visible:outline-offset-[-3px] [&_strong]:block [&_.course-tasks-meta]:block [&_time]:whitespace-nowrap [&_time]:text-xs max-[800px]:grid-cols-[minmax(0,1fr)_auto] max-[800px]:[&_.task-area]:hidden max-[800px]:[&_.task-assignment]:hidden" type="button" key={task.id} onClick={() => setDetailId(task.id)}>
          <span className="flex items-center gap-3"><img src={taskEdit} alt="" /><span><strong>{task.title}</strong><span className="course-tasks-meta text-xs text-(--ds-secondary)">{task.course}</span></span></span>
          <span className="task-area text-xs text-(--ds-secondary)">{task.area}</span>
          {task.dueDate ? <time className={task.overdue ? "text-(--ds-danger)" : undefined} title={deadlineAdjustment(task) ?? undefined} dateTime={task.dueDate}>{formatTaskDate(task.dueDate)}{deadlineAdjustment(task) && " ⓘ"}</time> : <span className="course-tasks-meta text-xs text-(--ds-secondary)">마감 없음</span>}
          <StatusTag tone={task.tone}>{taskStatusLabel(task.status)}</StatusTag>
          <span className="task-assignment text-xs text-(--ds-secondary)">{assignment(task)}</span>
          <img src={taskChevron} alt="" />
        </button>)}
        {!onViewAll && <div className="flex flex-wrap items-center justify-between gap-2 border-0 border-t border-solid border-(--ds-border) px-4 py-3">
          <span className="course-tasks-meta text-xs text-(--ds-secondary)" role="status">전체 {sorted.length}건 중 {start + 1}–{start + pageTasks.length}건</span>
          <Pagination size="small" current={page} pageSize={pageSize} total={sorted.length} onChange={setPage} showSizeChanger={false} />
        </div>}
      </Card>;
    }) : <FeedbackState state="empty" description={completedOnly && !completed ? '완료 제출한 업무가 없습니다.' : tasks.length ? '검색·필터 조건에 맞는 할 일이 없습니다.' : '표시할 할 일이 없습니다.'} />}
    </div>
    <TaskDetailDialog task={tasks.find(task => task.id === detailId)} onClose={() => setDetailId(null)} onComplete={onComplete} onCancelComplete={onCancelComplete} />
  </section>;
}
