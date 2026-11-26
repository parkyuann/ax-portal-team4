import { useSyncExternalStore } from 'react';

// 화면 폭에 따라 오버레이 방식(옆 패널·팝업·하단 시트)을 고를 때 사용한다.
export function useMediaQuery(query: string) {
  return useSyncExternalStore(
    (notify) => {
      const media = matchMedia(query);
      media.addEventListener('change', notify);
      return () => media.removeEventListener('change', notify);
    },
    () => matchMedia(query).matches,
    () => false,
  );
}
