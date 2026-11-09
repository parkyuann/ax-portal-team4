import { Tag } from 'antd';
import { tones } from './tokens.ts';

// 색상만으로 상태를 표현하지 않도록 호출자가 의미 있는 텍스트를 전달한다.
export function StatusTag({ tone = 'info', children }: { tone?: 'info' | 'warning' | 'danger' | 'success'; children?: React.ReactNode }) {
  if (!tones.includes(tone)) throw new Error(`지원하지 않는 상태 색상: ${tone}`);
  return <Tag className={`ds-status ds-status-${tone}`} variant="filled">{children}</Tag>;
}
