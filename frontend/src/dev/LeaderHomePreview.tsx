import type { ReactNode } from 'react';
import { FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';

export function LeaderHomePreview({ children }: { children: ReactNode }) {
  const { scenario, retry } = usePreviewLoadState('homeState');
  if (scenario === 'loading') return <FeedbackState state="loading" title="리더 홈을 불러오는 중입니다." />;
  if (scenario === 'error') return <FeedbackState state="error" title="리더 홈을 불러오지 못했습니다." onRetry={retry} />;
  if (scenario === 'empty') return <FeedbackState state="empty" title="현재 범위에 표시할 업무가 없습니다." />;
  return children;
}
