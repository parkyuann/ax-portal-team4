import { useEffect, useState } from 'react';
import type { AccountNotification } from "../../shared/layout/accountTypes.ts";
import { request } from '../auth/authApi.ts';
import { mockAssigneeBusinessId, mockAssigneeEnabled } from '../../mocks/config.ts';
import type { AssigneeHomeContent } from '../../dev/assigneeHomeSeeds.ts';
import type { AssigneeCourse } from './assigneeApi.ts';

export interface AssigneeDemo {
  courses: AssigneeCourse[];
  areas: { id: string; name: string }[];
  notifications: AccountNotification[];
  schedules: AssigneeHomeContent['schedules'];
}

export function useAssigneeDemo(businessId?: string | null) {
  const [demo, setDemo] = useState<{ businessId: string; data: AssigneeDemo }>();
  useEffect(() => {
    if (!mockAssigneeEnabled || !businessId || businessId !== mockAssigneeBusinessId) return;
    const controller = new AbortController();
    request<AssigneeDemo>('/dev/assignee-demo?businessId=' + encodeURIComponent(businessId), { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setDemo({ businessId, data }); })
      .catch(() => { if (!controller.signal.aborted) setDemo(undefined); });
    return () => controller.abort();
  }, [businessId]);
  return businessId && demo?.businessId === businessId ? demo.data : undefined;
}
