import { useEffect, useState } from 'react';
import { Modal } from 'antd';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { AssigneeTaskModalTitle } from '../tasks/AssigneeTaskModalTitle.tsx';
import { taskUi } from '../tasks/taskUi.ts';
import { FeedbackState, useDesignSystem } from '../../shared/design-system/index.ts';
import { AssigneeHome } from './AssigneeHome.tsx';
import { AssigneeCourseTasks } from './AssigneeCourseTasks.tsx';
import { AssigneeCourseDetail } from './AssigneeCourseDetail.tsx';
import { assigneeApi, assigneeTaskView } from './assigneeApi.ts';
import type { AssigneeCourse, AssigneeHomeSummary } from './assigneeApi.ts';
import { ApiError } from '../../shared/api/http.ts';
import { type TaskDetail, type TaskDto } from '../tasks/taskApi.ts';
import { lookupApi } from '../../shared/api/lookupApi.ts';

interface WorkspaceData {
  tasks: TaskDto[];
  todayTasks: TaskDto[];
  courses: AssigneeCourse[];
  areas: Map<string, string>;
  counts?: Awaited<ReturnType<typeof assigneeApi.taskCounts>>;
  homeSummary?: AssigneeHomeSummary;
}

export function AssigneeWorkspace({
  businessId,
  menu,
  today,
  userId,
  userName,
  onNavigate,
}: {
  businessId: string;
  menu: string;
  today: string;
  userId: string;
  userName: string;
  onNavigate: (menu: string) => void;
}) {
  const [data, setData] = useState<WorkspaceData>();
  const [error, setError] = useState<string>();
  const [revision, setRevision] = useState(0);
  const home = menu === 'home';
  const [selection, setSelection] = useState<{ id: string; menu: string }>();
  const taskId = selection?.menu === menu ? selection.id : undefined;
  const openTask = (id: string) => setSelection({ id, menu });
  const reload = () => setRevision((value) => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    setError(undefined);
    Promise.all([
      home ? assigneeApi.tasks(businessId, signal) : [],
      home ? assigneeApi.todayTasks(businessId, today, signal) : [],
      home ? undefined : assigneeApi.taskCounts(businessId, today, signal),
      home ? assigneeApi.homeSummary(businessId, signal) : undefined,
      assigneeApi.courses(businessId, signal),
      lookupApi.list('areas', businessId, signal).catch(() => ({ items: [] })),
    ])
      .then(([tasks, todayTasks, counts, homeSummary, courses, areas]) => {
        if (!signal.aborted)
          setData({
            tasks,
            todayTasks,
            counts,
            homeSummary,
            courses,
            areas: new Map(areas.items.map((area) => [area.id, area.name])),
          });
      })
      .catch((err) => {
        if (!signal.aborted) setError(err.message);
      });
    return () => controller.abort();
  }, [businessId, home, revision, today]);

  if (!data || home === Boolean(data.counts))
    return error === undefined ? (
      <FeedbackState state="loading" title="담당자 업무를 불러오는 중입니다." />
    ) : (
      <FeedbackState state="error" title="담당자 업무를 불러오지 못했습니다." description={error} onRetry={reload} />
    );

  const areas = new Map(data.areas);
  const tasks = data.tasks.map((task) => assigneeTaskView({ task, logs: [] }, today, areas));
  return (
    <>
      {error !== undefined && (
        <FeedbackState state="error" title="최신 업무를 불러오지 못했습니다." description={error} onRetry={reload} />
      )}
      {menu === 'home' ? (
        <AssigneeHome
          tasks={tasks}
          today={today}
          todayTasks={data.todayTasks.map((task) => assigneeTaskView({ task, logs: [] }, today, areas))}
          userName={userName}
          courses={data.courses}
          onNavigate={onNavigate}
          onOpenTask={openTask}
          homeSummary={data.homeSummary}
          renderCourse={(courseId) => (
            <AssigneeCourseDetail
              key={courseId}
              courseId={courseId}
              today={today}
              revision={revision}
              areas={areas}
              onOpenTask={openTask}
            />
          )}
        />
      ) : (
        <AssigneeCourseTasks
          key={menu}
          tasks={tasks}
          completedOnly={menu === 'completed'}
          onOpenTask={openTask}
          server={{ businessId, today, revision, counts: data.counts!, courses: data.courses, areas }}
        />
      )}
      {taskId && (
        <AssigneeTaskDialog
          key={taskId}
          taskId={taskId}
          today={today}
          areas={areas}
          user={{ id: userId, name: userName }}
          onClose={() => setSelection(undefined)}
          onChanged={(task) => {
            setData(
              (current) =>
                current && { ...current, tasks: current.tasks.map((row) => (row.id === task.id ? task : row)) },
            );
            reload();
          }}
          onConflict={reload}
        />
      )}
    </>
  );
}

function AssigneeTaskDialog({
  taskId,
  today,
  areas,
  user,
  onClose,
  onChanged,
  onConflict,
}: {
  taskId: string;
  today: string;
  areas: ReadonlyMap<string, string>;
  user: { id: string; name: string };
  onClose: () => void;
  onChanged: (task: TaskDto) => void;
  onConflict: () => void;
}) {
  const { getContainer } = useDesignSystem();
  const [detail, setDetail] = useState<TaskDetail>();
  const [error, setError] = useState<string>();
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setError(undefined);
    assigneeApi
      .detail(taskId, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setDetail(result);
      })
      .catch((err) => {
        if (!controller.signal.aborted) setError(err.message);
      });
    return () => controller.abort();
  }, [taskId, retry]);

  if (!detail)
    return (
      <Modal
        open
        title={<AssigneeTaskModalTitle title="할 일 상세" onBack={onClose} busy={false} />}
        width={640}
        centered
        closable={false}
        className={taskUi.assigneeDialog}
        footer={null}
        onCancel={onClose}
        getContainer={getContainer}
      >
        {error === undefined ? (
          <FeedbackState state="loading" />
        ) : (
          <FeedbackState state="error" description={error} onRetry={() => setRetry((value) => value + 1)} />
        )}
      </Modal>
    );

  async function change(action: 'complete' | 'cancel', memo: string) {
    try {
      onChanged(await assigneeApi.change(detail!.task, action, memo));
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        onConflict();
        try {
          setDetail(await assigneeApi.detail(taskId));
        } catch (cause) {
          throw new Error('업무 상태가 변경되었으나 최신 상태를 불러오지 못했습니다. 상세를 다시 열어 주세요.', {
            cause,
          });
        }
        throw new Error('다른 요청에서 업무 상태가 변경되었습니다. 최신 상태를 확인해 주세요.', { cause: err });
      }
      throw err;
    }
  }

  return (
    <TaskDetailDialog
      assignee
      task={assigneeTaskView(detail, today, areas, user)}
      onClose={onClose}
      onComplete={(_, memo) => change('complete', memo)}
      onCancelComplete={(_, memo) => change('cancel', memo)}
    />
  );
}
