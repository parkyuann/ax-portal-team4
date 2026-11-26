import { createContext, useContext } from 'react';
import type { ReactNode } from 'react';
import { StatusTag } from '../../shared/design-system/index.ts';
import userIcon from './assets/user.svg';

export const LabelContext = createContext<{
  organizations: { id: string; name: string }[];
  areas: { id: string; name: string }[];
}>({ organizations: [], areas: [] });
export function useLabels() {
  const labels = useContext(LabelContext);
  return {
    org: (id: string | null) =>
      id ? (labels.organizations.find((item) => item.id === id)?.name ?? '조직명 확인 필요') : '소속 미배정',
    area: (id: string) =>
      labels.areas.find((item) => item.id === id)?.name ?? (id.startsWith('영역 ') ? id : '영역명 확인 필요'),
  };
}
export function LeaderAvatar() {
  return (
    <span className="inline-flex size-5 shrink-0 items-center justify-center rounded-full bg-(--ds-border)">
      <img src={userIcon} alt="" />
    </span>
  );
}
export function LeaderBadge({
  children,
  danger = false,
  neutral = false,
}: {
  children: ReactNode;
  danger?: boolean;
  neutral?: boolean;
}) {
  return <StatusTag tone={danger ? 'danger' : neutral ? 'neutral' : 'progress'}>{children}</StatusTag>;
}
