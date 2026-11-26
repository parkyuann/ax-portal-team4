import { Button } from 'antd';
import { useId, useState, type ReactNode } from 'react';
import { paths } from '../auth/authApi.ts';
import { leaderUi } from '../leader/leaderUi.ts';
import { useLabels } from '../leader/leaderView.tsx';
import { courseDurationDays, courseLengthLabel, LONG_COURSE_DAYS } from './courseLength.ts';
import type { CourseFields } from './courseWrite.ts';
import { request } from '../../shared/api/http.ts';
import { queryString } from '../../shared/api/page.ts';
import { userApi } from '../users/userApi.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

type Course = CourseFields & { id: string; externalKey: string };

/** 수정 화면을 열고 저장·취소 후 업무 확인 화면으로 돌아오는 주소. */
export function courseEditHref(businessId: string, courseId: string) {
  return (
    paths.workspace +
    '?' +
    queryString({ view: 'courses', business: businessId, courseId, mode: 'edit', returnTo: 'task-review' })
  );
}

// 테두리 박스 하나에 레이블 → 값 → 보조 문구를 위아래로 둔다.
function Fact({ label, children, note }: { label: string; children: ReactNode; note?: ReactNode }) {
  return (
    <div className="grid min-w-0 content-start gap-1.5 rounded-xl border border-(--ds-border) bg-(--ds-workspaceSurface) px-5 py-4">
      <dt className="text-xs text-(--ds-secondary)">{label}</dt>
      <dd className="m-0 break-all text-sm leading-[21px] font-semibold text-(--ds-text) tabular-nums">{children}</dd>
      {note && <dd className="m-0 text-xs text-(--ds-muted)">{note}</dd>}
    </div>
  );
}

/** 업무 확인 화면 상단에 선택한 과정의 기본 정보(CRS02)와 수정 진입을 보여 준다. 유형은 서버 응답값이다. */
export function CourseSummaryCard({ businessId, courseId }: { businessId: string; courseId: string }) {
  const labels = useLabels();
  // 모바일(640px 미만)에서만 접을 수 있다. 넓은 화면은 항상 펼쳐 둔다.
  const [open, setOpen] = useState(true);
  const bodyId = useId();
  const detail = useAsyncLoad(
    async (signal) => {
      const course = await request<Course>('/courses/' + encodeURIComponent(courseId), { signal });
      const ids = [...new Set(course.assignees.flatMap((group) => group.userIds))];
      // 이름을 못 불러와도 과정 정보는 보여 준다.
      const names = await Promise.all(
        ids.map((id) =>
          userApi.user(id, signal).then(
            (user) => [id, user.name] as const,
            () => [id, ''] as const,
          ),
        ),
      );
      return { course, names: new Map(names) };
    },
    [courseId],
  );

  const header = (
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h2>
        <button
          type="button"
          aria-expanded={open}
          aria-controls={bodyId}
          onClick={() => setOpen((value) => !value)}
          className="flex items-center gap-1.5 border-0 bg-transparent p-0 text-left text-(--ds-text) [font:inherit] sm:pointer-events-none"
        >
          과정 정보
          <svg
            width="18"
            height="18"
            viewBox="0 0 24 24"
            fill="none"
            aria-hidden
            className={'transition-transform sm:hidden ' + (open ? 'rotate-180' : '')}
          >
            <path d="m6 9 6 6 6-6" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          <span className="sr-only sm:hidden">{open ? '접기' : '펼치기'}</span>
        </button>
      </h2>
      <Button type="primary" href={courseEditHref(businessId, courseId)} className="h-9! rounded-lg! px-4! font-bold!">
        과정 정보 수정
      </Button>
    </div>
  );
  const body = (open ? 'grid' : 'hidden') + ' gap-5 sm:grid';
  if (detail.loading || detail.error)
    return (
      <section className={leaderUi.card + ' grid gap-5'}>
        {header}
        <div id={bodyId} className={body}>
          <AsyncLoadState {...detail} />
        </div>
      </section>
    );

  const { course, names } = detail.data!;
  const days = courseDurationDays(course.startDate, course.endDate);
  const groups = course.assignees.filter((group) => group.userIds.length);

  return (
    <section className={leaderUi.card + ' grid gap-5'} aria-label="과정 정보">
      {header}
      <div id={bodyId} className={body}>
        <dl className="m-0 grid grid-cols-2 gap-3 lg:grid-cols-3 xl:grid-cols-5 max-sm:grid-cols-1">
          <Fact label="운영 기간" note={days !== undefined && `총 ${days}일`}>
            {course.startDate} ~ {course.endDate}
          </Fact>
          <Fact label="과정 유형" note={`${LONG_COURSE_DAYS}일 이상이면 장기`}>
            {course.lengthType ? courseLengthLabel(course.lengthType) : '—'}
          </Fact>
          <Fact label="정원">{course.capacity}명</Fact>
          <Fact label="소속 조직">{labels.org(course.orgUnitId)}</Fact>
          <Fact label="외부 키">{course.externalKey}</Fact>
        </dl>
        <div className="grid gap-2.5">
          <h3 className="m-0 text-xs font-normal text-(--ds-secondary)">영역별 담당자</h3>
          {groups.length ? (
            <ul className="m-0 flex flex-wrap gap-2 p-0 [list-style:none]">
              {groups.map((group) => (
                <li
                  key={group.areaId}
                  className="inline-flex items-center gap-2 rounded-full border border-(--ds-border) bg-(--ds-subtle) px-3.5 py-1.5 text-[13px]"
                >
                  <span className="text-(--ds-secondary)">{labels.area(group.areaId)}</span>
                  <span className="h-3 w-px bg-(--ds-border)" aria-hidden />
                  <span className="font-bold">
                    {group.userIds.every((id) => names.get(id))
                      ? group.userIds.map((id) => names.get(id)).join(', ')
                      : group.userIds.length + '명'}
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-[13px] text-(--ds-muted)">배정된 담당자가 없습니다.</p>
          )}
        </div>
      </div>
    </section>
  );
}
