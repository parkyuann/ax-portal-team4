import { useEffect, useState } from 'react';
import { Alert } from 'antd';
import { request } from '../auth/authApi.ts';
import { LeaderReviews } from './LeaderReviewViews.tsx';
import { CourseSummaryCard } from '../courses/CourseSummaryCard.tsx';
import { readCourseReviewResult } from '../courses/courseUpdateNotice.ts';
import { leaderApi, queryString } from './leaderApi.ts';
import type { Page } from './leaderApi.ts';
import { completionLogQuery } from './leaderData.ts';
import type { LeaderDataSource } from './leaderData.ts';
import { LabelContext, LeaderLoadState, useLeaderLoad } from './leaderView.tsx';

type CourseOption = { id: string; name: string; orgUnitId?: string | null };

export function AdminTaskReviews({ businessId, source, initialCourseId }: { businessId: string; source: LeaderDataSource; initialCourseId: string }) {
  const [course, setCourse] = useState(initialCourseId);
  const [notice, setNotice] = useState(() => {
    const params = new URLSearchParams(location.search);
    return params.get('business') === businessId && initialCourseId && params.get('courseId') === initialCourseId
      ? readCourseReviewResult(params)
      : '';
  });
  useEffect(() => {
    const url = new URL(location.href);
    if (url.searchParams.has('recalculatedCount') || url.searchParams.has('preservedCompletedCount')) {
      url.searchParams.delete('recalculatedCount');
      url.searchParams.delete('preservedCompletedCount');
      history.replaceState(history.state, '', url);
    }
  }, []);
  function changeCourse(id: string) {
    const url = new URL(location.href);
    if (id) url.searchParams.set('courseId', id);
    else url.searchParams.delete('courseId');
    history.replaceState(history.state, '', url);
    setNotice('');
    setCourse(id);
  }
  const labels = useLeaderLoad(signal => source.labels(signal), [source]);
  const courses = useLeaderLoad(async signal => {
    const options: CourseOption[] = [];
    for (let page = 1; ; page += 1) {
      const result = await request<Page<CourseOption>>('/courses?' + queryString({ businessId, page, size: 100 }), { signal });
      options.push(...result.items);
      if (page >= result.totalPages) return options;
    }
  }, [businessId]);
  const counts = useLeaderLoad(async signal => Object.fromEntries(await Promise.all(
    (['PENDING', 'REVIEWED', 'CANCEL'] as const).map(async tab => {
      const data = await leaderApi.logs(completionLogQuery(businessId, tab, 1, 1, course || undefined), signal);
      return [tab, data.totalElements] as const;
    }),
  )), [businessId, course]);

  return <LabelContext.Provider value={labels.data ?? { areas: [], organizations: [] }}>
    {notice && <Alert className="mb-4" showIcon type="success" title={notice} />}
    {courses.error && <LeaderLoadState {...courses} />}
    <LeaderReviews source={source} onChanged={counts.retry}
      admin={{ course, setCourse: changeCourse, courses: courses.data ?? [], counts: counts.data, cancel: leaderApi.cancel,
        summary: course ? <CourseSummaryCard key={course} businessId={businessId} courseId={course} /> : undefined }} />
  </LabelContext.Provider>;
}
