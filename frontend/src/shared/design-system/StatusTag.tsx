import { Tag } from 'antd';
import { tones } from './tokens.ts';

// 색상만으로 상태를 표현하지 않도록 호출자가 의미 있는 텍스트를 전달한다.
export function StatusTag({
  tone = 'info',
  children,
  todayDeadline = false,
  lightProgress = false,
}: {
  tone?: (typeof tones)[number];
  children?: React.ReactNode;
  todayDeadline?: boolean;
  lightProgress?: boolean;
}) {
  if (!tones.includes(tone)) throw new Error(`지원하지 않는 상태 색상: ${tone}`);
  return (
    <Tag
      className={`ds-status ds-status-${tone}${todayDeadline ? ' ds-status-today-deadline' : ''}${lightProgress ? ' ds-status-light-progress' : ''}`}
      variant="filled"
    >
      {children}
    </Tag>
  );
}
