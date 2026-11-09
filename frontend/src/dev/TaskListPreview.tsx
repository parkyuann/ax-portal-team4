import type { ComponentType } from 'react';
import type { TaskListProps, TaskMutation } from '../features/tasks/types.ts';
import { AssigneeCourseTasks } from '../features/assignee/AssigneeCourseTasks.tsx';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import type { ReviewSubmission } from '../features/leader/LeaderPendingSubmissions.tsx';

// 주소로만 접근하는 개발 전용 시나리오. 운영 API 응답을 대신하지 않는다.
interface TaskListPreviewProps extends TaskListProps {
  component?: ComponentType<TaskListProps>;
  completedOnly?: boolean;
  showFilters?: boolean;
  onComplete?: TaskMutation;
  onCancelComplete?: TaskMutation;
  onReview?: ReviewSubmission;
}

export function TaskListPreview(props: TaskListPreviewProps) {
  const { component: List = AssigneeCourseTasks, ...listProps } = props;
  const { scenario, retry } = usePreviewLoadState('listState');
  return <List {...listProps} tasks={scenario === 'empty' ? [] : props.tasks}
    state={scenario === 'empty' ? 'ready' : scenario} onRetry={retry} />;
}
