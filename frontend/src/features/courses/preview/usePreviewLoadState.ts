import { useEffect, useRef, useState } from 'react';

type Scenario = 'ready' | 'loading' | 'error' | 'empty';

// 개발 미리보기에서만 주소로 조회 상태를 재현한다.
export function usePreviewLoadState(
  param:
    | 'listState'
    | 'homeState'
    | 'resultState'
    | 'detailState'
    | 'holidayState'
    | 'tokenState'
    | 'auditState'
    | 'statisticsState',
) {
  const [scenario, setScenario] = useState<Scenario>(() => {
    const value = new URLSearchParams(location.search).get(param);
    return value === 'loading' || value === 'error' || value === 'empty' ? value : 'ready';
  });
  const retryTimer = useRef<number | null>(null);
  useEffect(() => () => clearTimeout(retryTimer.current ?? undefined), []);

  function retry() {
    if (retryTimer.current !== null) return;
    setScenario('loading');
    retryTimer.current = window.setTimeout(() => {
      retryTimer.current = null;
      const url = new URL(location.href);
      url.searchParams.delete(param);
      history.replaceState(history.state, '', url);
      setScenario('ready');
    }, 400);
  }
  return { scenario, retry };
}
