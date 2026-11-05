import { taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task, TaskListProps, TaskMutation } from '../tasks/types.ts';
import { useEffect, useState } from 'react';
import { Button, Card, Input, Pagination, Select, Tabs } from 'antd';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { isCompleted } from '../tasks/taskStatus.ts';
import { compareTaskDueDates, formatTaskDate } from '../tasks/taskDates.ts';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import searchIcon from '../tasks/assets/task-search.svg';
import './assignee-course-tasks.css';

const pageSize = 5;
const taskViews = ['all', 'active', 'completed', 'delegated'];

function assignment(task: Task) {
  return task.delegate ? `대리: ${task.delegate}` : '본인';
}

export function AssigneeCourseTasks({ tasks, onViewAll, onComplete, onCancelComplete, completedOnly = false, state = 'ready', onRetry }: TaskListProps & { onViewAll?: () => void; onComplete?: TaskMutation; onCancelComplete?: TaskMutation; completedOnly?: boolean }) {
  const [detail, setDetail] = useState<Task | null>(null);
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

  return <section className="course-tasks mt-5 grid gap-3" aria-label={completedOnly ? '완료한 할 일' : '과정별 주요 할 일'}>
    {onViewAll && <header className="course-tasks-heading flex items-center justify-between gap-3">
      <h2>과정별 주요 할 일</h2>
      <Button type="link" onClick={onViewAll}>전체 내 할 일 {tasks.length}건 →</Button>
    </header>}
    {onViewAll ? <p className="course-tasks-meta">전체 목록은 마감일 내림차순 ↓ · 본인 {tasks.length - delegated}건 / 위임받은 업무 {delegated}건</p> :
      <Card className="course-task-filters">
        {completedOnly ? <p className="course-tasks-meta">완료 제출 {completed}건 · 리더 확인 대기 포함</p> : <Tabs activeKey={view} onChange={value => updateFilter(setView, value)} items={tabs} />}
        <div className="course-task-filter-controls flex flex-wrap gap-3">
          <Input aria-label="할 일 또는 과정명 검색" placeholder="할 일 또는 과정명 검색" value={query} maxLength={200} onChange={event => updateFilter(setQuery, event.target.value)} prefix={<img src={searchIcon} alt="" />} allowClear />
          <Select aria-label="과정 필터" placeholder="전체 과정" allowClear value={courseFilter} onChange={value => updateFilter(setCourseFilter, value)} options={[...new Set(tasks.map(task => task.course))].map(value => ({ value, label: value }))} />
          <Select aria-label="영역 필터" placeholder="전체 영역" allowClear value={areaFilter} onChange={value => updateFilter(setAreaFilter, value)} options={[...new Set(tasks.map(task => task.area))].map(value => ({ value, label: value }))} />
          <Button onClick={() => updateFilter(setAscending, !ascending)}>마감일 {ascending ? '오름차순 ↑' : '내림차순 ↓'}</Button>
        </div>
      </Card>}
    {visible.length ? groups.map(([course, rows]) => {
      const proxyCount = rows.filter(task => task.delegate).length;
      return <Card key={course} className="course-task-group">
        {course && <div className="course-task-group-heading flex items-center justify-between gap-3 px-4 py-3">
          <h3>{course}</h3>
          <span className="course-tasks-meta">본인 {rows.length - proxyCount}{proxyCount > 0 && ` · 대리 ${proxyCount}`}</span>
        </div>}
        {rows.map(task => <button className="course-task-row" type="button" key={task.id} onClick={() => setDetail(task)}>
          <span><strong>{task.title}</strong><span className="course-tasks-meta">{!course && `${task.course} · `}{task.area} · {assignment(task)}</span></span>
          {task.dueDate ? <time dateTime={task.dueDate}>{formatTaskDate(task.dueDate)}</time> : <span className="course-tasks-meta">마감 없음</span>}
          <StatusTag tone={task.tone}>{taskStatusLabel(task.status)}</StatusTag>
          <span className="course-task-chevron" aria-hidden="true">›</span>
        </button>)}
        {!onViewAll && <div className="flex flex-wrap items-center justify-between gap-2 border-t border-solid border-(--ds-border) px-4 py-3">
          <span className="course-tasks-meta" role="status">전체 {sorted.length}건 중 {start + 1}–{start + pageTasks.length}건</span>
          <Pagination size="small" current={page} pageSize={pageSize} total={sorted.length} onChange={setPage} showSizeChanger={false} />
        </div>}
      </Card>;
    }) : <FeedbackState state="empty" description={completedOnly && !completed ? '완료 제출한 업무가 없습니다.' : tasks.length ? '검색·필터 조건에 맞는 할 일이 없습니다.' : '표시할 할 일이 없습니다.'} />}
    <TaskDetailDialog task={detail} onClose={() => setDetail(null)} onComplete={onComplete} onCancelComplete={onCancelComplete} />
  </section>;
}
