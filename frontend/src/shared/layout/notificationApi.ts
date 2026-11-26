import type { AccountNotification } from './accountTypes.ts';
import { request } from '../api/http.ts';

interface NotificationPage {
  items: {
    id: string;
    kind: 'APPROVED' | 'ANNOUNCEMENT' | 'DELEGATE' | 'ASSIGNED';
    title: string;
    description: string | null;
    createdAt: string;
    read: boolean;
  }[];
  totalPages: number;
  unreadCount: number;
}

const kinds = {
  APPROVED: 'approved',
  ANNOUNCEMENT: 'announcement',
  DELEGATE: 'delegate',
  ASSIGNED: 'assigned',
} as const;
const dateFormat = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  month: 'numeric',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});

export async function listNotifications(page: number, unreadOnly: boolean, signal: AbortSignal) {
  const query = new URLSearchParams({ page: String(page), unreadOnly: String(unreadOnly) });
  const result = await request<NotificationPage>(`/me/notifications?${query}`, { signal });
  const items: AccountNotification[] = result.items.map((item) => ({
    id: item.id,
    kind: kinds[item.kind],
    title: item.title,
    description: item.description ?? undefined,
    time: dateFormat.format(new Date(item.createdAt)),
    read: item.read,
  }));
  return { items, totalPages: result.totalPages, unreadCount: result.unreadCount };
}

export function readNotifications(ids?: string[]) {
  return request<{ readCount: number }>('/me/notifications/read', {
    method: 'POST',
    body: ids ? { ids } : { all: true },
  });
}
