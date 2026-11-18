import { createContext, useContext, useEffect, useState } from 'react';
import type { DependencyList, ReactNode } from 'react';
import { FeedbackState } from '../../shared/design-system/index.ts';
import userIcon from './assets/user.svg';

export const LabelContext = createContext<{ organizations: { id: string; name: string }[]; areas: { id: string; name: string }[] }>({ organizations: [], areas: [] });
export function useLabels() {
  const labels = useContext(LabelContext);
  return {
    org: (id: string | null) => id ? labels.organizations.find(item => item.id === id)?.name ?? '조직명 확인 필요' : '소속 미배정',
    area: (id: string) => labels.areas.find(item => item.id === id)?.name ?? (id.startsWith('영역 ') ? id : '영역명 확인 필요'),
  };
}
export function useLeaderLoad<T>(load: (signal: AbortSignal) => Promise<T>, deps: DependencyList) {
  const [result, setResult] = useState<{ data?: T; error?: string; loading: boolean }>({ loading: true });
  const [revision, reload] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResult({ loading: true });
    Promise.resolve().then(() => load(controller.signal)).then(data => {
      if (!controller.signal.aborted) setResult({ data, loading: false });
    }).catch(error => {
      if (!controller.signal.aborted) setResult({ error: error instanceof Error ? error.message : '조회하지 못했습니다.', loading: false });
    });
    return () => controller.abort();
    // deps are the resource identity supplied by each caller.
  }, [...deps, revision]);
  return { ...result, retry: () => reload(n => n + 1) };
}
export function LeaderLoadState({ loading, error, retry }: { loading: boolean; error?: string; retry: () => void }) {
  return loading ? <FeedbackState state="loading" title="불러오는 중입니다." /> : error ? <div className="[&_.ant-result-icon_.anticon]:text-[40px]! [&_.ant-result-title]:text-sm! [&_.ant-result-title]:leading-[22px]! [&_.ant-result-subtitle]:text-xs! [&_.ant-btn]:text-xs!">
    <FeedbackState state="error" title={error} onRetry={retry} />
  </div> : null;
}
export function LeaderAvatar() {
  return <span className="inline-flex size-5 shrink-0 items-center justify-center rounded-full bg-(--ds-border)"><img src={userIcon} alt="" /></span>;
}
export function LeaderBadge({ children, danger = false, neutral = false }: { children: ReactNode; danger?: boolean; neutral?: boolean }) {
  return <span className={`inline-flex w-fit items-center whitespace-nowrap rounded px-2 py-[3px] text-xs font-bold leading-[18px] ${danger ? 'bg-(--ds-dangerBg) text-(--ds-danger)' : neutral ? 'bg-(--ds-subtle) text-(--ds-secondary)' : 'bg-(--ds-brandTint) text-(--ds-brand)'}`}>{children}</span>;
}
