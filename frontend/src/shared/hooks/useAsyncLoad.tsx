import { useEffect, useState } from 'react';
import type { DependencyList } from 'react';
import { FeedbackState } from '../design-system/index.ts';

// 화면 진입·조건 변경 때 서버 데이터를 불러오고, 이전 요청은 취소한다.
export function useAsyncLoad<T>(load: (signal: AbortSignal) => Promise<T>, deps: DependencyList) {
  const [result, setResult] = useState<{ data?: T; error?: string; loading: boolean }>({ loading: true });
  const [revision, reload] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResult({ loading: true });
    Promise.resolve()
      .then(() => load(controller.signal))
      .then((data) => {
        if (!controller.signal.aborted) setResult({ data, loading: false });
      })
      .catch((error) => {
        if (!controller.signal.aborted)
          setResult({ error: error instanceof Error ? error.message : '조회하지 못했습니다.', loading: false });
      });
    return () => controller.abort();
    // deps are the resource identity supplied by each caller.
  }, [...deps, revision]);
  return { ...result, retry: () => reload((n) => n + 1) };
}

export function AsyncLoadState({ loading, error, retry }: { loading: boolean; error?: string; retry: () => void }) {
  return loading ? (
    <FeedbackState state="loading" title="불러오는 중입니다." />
  ) : error ? (
    <div className="[&_.ant-result-icon_.anticon]:text-[40px]! [&_.ant-result-title]:text-sm! [&_.ant-result-title]:leading-[22px]! [&_.ant-result-subtitle]:text-xs! [&_.ant-btn]:text-xs!">
      <FeedbackState state="error" title={error} onRetry={retry} />
    </div>
  ) : null;
}
