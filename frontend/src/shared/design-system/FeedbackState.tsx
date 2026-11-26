import { Button, Empty, Result, Spin } from 'antd';

export function FeedbackState({
  state,
  title,
  description,
  onRetry,
}: {
  state: 'loading' | 'error' | 'empty';
  title?: string;
  description?: string;
  onRetry?: () => void;
}) {
  if (state === 'loading')
    return (
      <div className="ds-feedback" role="status" aria-live="polite">
        <Spin />
        <p>{title || '불러오는 중입니다.'}</p>
      </div>
    );
  if (state === 'empty')
    return (
      <div className="ds-feedback">
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={title || '표시할 내용이 없습니다.'} />
        {description && <p className="ds-muted">{description}</p>}
      </div>
    );
  if (state === 'error')
    return (
      <div role="alert">
        <Result
          status="error"
          title={title || '불러오지 못했습니다.'}
          subTitle={description}
          extra={onRetry && <Button onClick={onRetry}>다시 시도</Button>}
        />
      </div>
    );
  throw new Error(`지원하지 않는 피드백 상태: ${state}`);
}
