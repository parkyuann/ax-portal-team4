import { useEffect, useState } from 'react';
import { koreaDate } from './taskOverview.ts';

export function useTaskToday() {
  const [today, setToday] = useState(koreaDate);
  useEffect(() => {
    // 한국 날짜가 바뀌면 열린 화면의 표시·집계도 갱신한다.
    const update = () => setToday(koreaDate());
    const timer = window.setInterval(update, 1000);
    window.addEventListener('focus', update);
    return () => {
      clearInterval(timer);
      window.removeEventListener('focus', update);
    };
  }, []);
  return today;
}
