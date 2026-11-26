import { useCallback, useEffect, useState } from 'react';
import { Alert, Dropdown, Input, Pagination } from 'antd';
import { paths } from '../../auth/authApi.ts';
import { previewCourseSchedule } from '../../courses/courseSchedulePreview.ts';
import { CourseForm } from '../../courses/CourseForm.tsx';
import { courseDurationDays, courseLengthLabel, courseLengthOf } from '../../courses/courseLength.ts';
import { courseReviewResultUrl, courseUpdateNotice } from '../../courses/courseUpdateNotice.ts';
import type { CourseFields } from '../../courses/courseWrite.ts';
import { leaderUi } from '../../leader/leaderUi.ts';
import uploadIcon from '../../courses/assets/admin-upload.svg';
import addIcon from '../../courses/assets/admin-add.svg';
import searchIcon from '../../courses/assets/admin-search.svg';
import filterIcon from '../../courses/assets/admin-filter.svg';
import sortIcon from '../../courses/assets/admin-sort.svg';
import detailIcon from '../../courses/assets/admin-detail.svg';
import { StatusTag } from '../../../shared/design-system/index.ts';
import { kstDate } from '../reports/complianceReport.ts';
import { FeedbackState } from '../../../shared/design-system/index.ts';
import { request } from '../../../shared/api/http.ts';
import { queryString, type Page } from '../../../shared/api/page.ts';
import { lookupApi } from '../../../shared/api/lookupApi.ts';
import { userApi } from '../../users/userApi.ts';
import { useAsyncLoad } from '../../../shared/hooks/useAsyncLoad.tsx';

type Course = CourseFields & { id: string; externalKey: string; version: number };
type Option = { value: string; label: string };
type Lookup = {
  areas: Option[];
  organizations: Option[];
  users: Option[];
  orgLeaders: Record<string, string[]>;
  areaLeaders: Record<string, string[]>;
};
const pageSize = 5;
const statuses = [
  { key: 'ALL', label: '전체' },
  { key: 'ONGOING', label: '운영 중' },
  { key: 'UPCOMING', label: '개강 예정' },
  { key: 'ENDED', label: '종료' },
] as const;

async function loadPages<T>(load: (page: number) => Promise<Page<T>>) {
  const items: T[] = [];
  for (let page = 1; ; page += 1) {
    const result = await load(page);
    items.push(...result.items);
    if (page >= result.totalPages) return items;
  }
}

function useCourseProgress(visibleIds: string, revision: number) {
  const result = useAsyncLoad(
    async (signal) =>
      Object.fromEntries(
        await Promise.all(
          (JSON.parse(visibleIds) as string[]).map(async (id) => {
            const endpoint = '/courses/' + encodeURIComponent(id) + '/tasks?';
            try {
              const [all, done] = await Promise.all([
                request<Page<unknown>>(endpoint + queryString({ size: 1 }), { signal }),
                request<Page<unknown>>(endpoint + queryString({ size: 1, status: 'DONE' }), { signal }),
              ]);
              const counts =
                Number.isInteger(all.totalElements) && Number.isInteger(done.totalElements)
                  ? { total: all.totalElements, done: done.totalElements }
                  : undefined;
              return [id, counts] as const;
            } catch {
              return [id, undefined] as const;
            }
          }),
        ),
      ),
    [visibleIds, revision],
  );
  return result.data;
}

export function AdminCourses({ businessId, onImport }: { businessId: string; onImport?: () => void }) {
  const [page, setPage] = useState(1);
  const [status, setStatus] = useState('ALL');
  const [newest, setNewest] = useState(true);
  const [organization, setOrganization] = useState('');
  const [query, setQuery] = useState('');
  const [result, setResult] = useState<Course[]>();
  // 업무 확인 화면의 '과정 정보 수정'은 courseId·mode=edit·returnTo=task-review 주소로 들어와 바로 수정 화면을 연다.
  const [entry] = useState(() => {
    const params = new URLSearchParams(location.search);
    const courseId = params.get('mode') === 'edit' ? (params.get('courseId') ?? undefined) : undefined;
    return { courseId, fromReview: Boolean(courseId) && params.get('returnTo') === 'task-review' };
  });
  const [selected, setSelected] = useState<string | undefined>(entry.courseId);
  const [detail, setDetail] = useState<Course>();
  const [mode, setMode] = useState<'create' | 'edit' | undefined>(entry.courseId ? 'edit' : undefined);
  const [lookup, setLookup] = useState<Lookup>();
  const [error, setError] = useState(false);
  const [detailError, setDetailError] = useState(false);
  const [lookupError, setLookupError] = useState(false);
  const [revision, reload] = useState(0);
  const [detailRevision, reloadDetail] = useState(0);
  const [lookupRevision, reloadLookup] = useState(0);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    setError(false);
    setResult(undefined);
    loadPages((page) =>
      request<Page<Course>>('/courses?' + queryString({ businessId, page, size: 100 }), { signal: controller.signal }),
    )
      .then((data) => {
        if (!controller.signal.aborted) setResult(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setError(true);
      });
    return () => controller.abort();
  }, [businessId, revision]);

  const directory = useAsyncLoad(
    async (signal) => {
      const [organizations, areas, users] = await Promise.all([
        lookupApi.list('org-units', businessId, signal),
        lookupApi.list('areas', businessId, signal),
        loadPages((page) => userApi.users({ page, size: 100 }, signal)).catch(() => []),
      ]);
      return {
        organizations: organizations.items,
        areas: areas.items,
        users: Object.fromEntries(users.map((user) => [user.id, user.name])),
      };
    },
    [businessId],
  );

  useEffect(() => {
    if (!selected) return;
    const controller = new AbortController();
    setDetail(undefined);
    setDetailError(false);
    request<Course>('/courses/' + encodeURIComponent(selected), { signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted) setDetail(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setDetailError(true);
      });
    return () => controller.abort();
  }, [selected, detailRevision]);

  useEffect(() => {
    if (!mode) return;
    const controller = new AbortController();
    setLookupError(false);
    setLookup(undefined);
    async function load() {
      const [orgs, areas, first] = await Promise.all([
        lookupApi.list('org-units', businessId, controller.signal),
        lookupApi.list('areas', businessId, controller.signal),
        userApi.users({ status: 'ACTIVE', page: 1, size: 100 }, controller.signal),
      ]);
      const users = [...first.items];
      for (let page = 2; page <= first.totalPages; page += 1) {
        const next = await userApi.users({ status: 'ACTIVE', page, size: 100 }, controller.signal);
        users.push(...next.items);
      }
      if (controller.signal.aborted) return;
      const organizationIds = new Set(orgs.items.map((item) => item.id));
      const options = (items: { id: string; name: string }[]) =>
        items.map((item) => ({ value: item.id, label: item.name }));
      const orgLeaders: Record<string, string[]> = {},
        areaLeaders: Record<string, string[]> = {};
      for (const user of users)
        for (const role of user.roles) {
          if (role.role !== 'LEADER' || role.businessId !== businessId || !role.scopeId) continue;
          if (role.scopeType === 'ORG_UNIT') (orgLeaders[role.scopeId] ??= []).push(user.name);
          if (role.scopeType === 'AREA') (areaLeaders[role.scopeId] ??= []).push(user.name);
        }
      setLookup({
        orgLeaders,
        areaLeaders,
        organizations: options(orgs.items.filter((item) => item.active || detail?.orgUnitId === item.id)),
        areas: options(
          areas.items.filter((item) => item.active || detail?.assignees.some((group) => group.areaId === item.id)),
        ),
        users: options(
          users.filter(
            (item) =>
              (item.orgUnitId && organizationIds.has(item.orgUnitId)) ||
              item.roles.some((role) => role.businessId === businessId),
          ),
        ),
      });
    }
    void load().catch(() => {
      if (!controller.signal.aborted) setLookupError(true);
    });
    return () => controller.abort();
  }, [businessId, mode, detail, lookupRevision]);

  const onPreview = useCallback(
    (fields: CourseFields, signal: AbortSignal) => previewCourseSchedule(businessId, fields, signal),
    [businessId],
  );

  async function checkExternalKey(key: string) {
    for (let page = 1; ; page += 1) {
      const result = await request<Page<Course>>('/courses?' + queryString({ businessId, q: key, page, size: 100 }));
      if (result.items.some((row) => row.externalKey === key)) return true;
      if (page >= result.totalPages) return false;
    }
  }

  const activeCourse = mode === 'edit' ? detail : undefined;
  const listUrl = new URL(location.href);
  listUrl.searchParams.delete('courseId');
  listUrl.searchParams.delete('mode');

  const day = kstDate(new Date());
  const courses = result ?? [];
  const courseStatus = (row: Course) => (row.startDate > day ? 'UPCOMING' : row.endDate < day ? 'ENDED' : 'ONGOING');
  const counts = Object.fromEntries(
    statuses.map(({ key }) => [key, courses.filter((row) => key === 'ALL' || courseStatus(row) === key).length]),
  );
  const assigneeIds = (row: Course) => [...new Set(row.assignees.flatMap((group) => group.userIds))];
  const unassigned = courses.filter((row) => !assigneeIds(row).length).length;
  const keyword = query.trim().toLocaleLowerCase();
  const filtered = courses.filter(
    (row) =>
      (status === 'ALL' || courseStatus(row) === status) &&
      (!organization || row.orgUnitId === organization) &&
      (!keyword || [row.name, row.externalKey].some((value) => value.toLocaleLowerCase().includes(keyword))),
  );
  if (!newest) filtered.reverse();
  const currentPage = Math.min(page, Math.max(1, Math.ceil(filtered.length / pageSize)));
  const rows = filtered.slice((currentPage - 1) * pageSize, currentPage * pageSize);
  const visibleIds = JSON.stringify(mode ? [] : rows.map((row) => row.id));
  const progress = useCourseProgress(visibleIds, revision);
  const control =
    'inline-flex h-[38px] items-center justify-center gap-1.5 whitespace-nowrap rounded-md border px-3 text-[13px] font-bold';
  const secondary =
    control + ' border-(--ds-border) bg-(--ds-workspaceSurface) text-(--ds-text) hover:bg-(--ds-subtle)';

  const reviewHref = selected
    ? paths.workspace + '?' + queryString({ view: 'task-review', courseId: selected, business: businessId })
    : listUrl.href;
  // 업무 확인 화면에서 들어온 수정은 취소 후 그 화면으로 돌아간다.
  const leaveForm = () => {
    if (entry.fromReview && mode === 'edit') location.assign(reviewHref);
    else setMode(undefined);
  };

  if (mode) {
    if (lookupError || (mode === 'edit' && detailError))
      return (
        <FeedbackState
          state="error"
          onRetry={() => {
            reloadLookup((value) => value + 1);
            reloadDetail((value) => value + 1);
          }}
        />
      );
    if (!lookup || (mode === 'edit' && !detail)) return <FeedbackState state="loading" />;
    return (
      <CourseForm
        key={mode + (activeCourse?.id ?? '')}
        lookup={lookup}
        listHref={entry.fromReview ? reviewHref : listUrl.href}
        cancelHref={entry.fromReview ? reviewHref : listUrl.href}
        onBack={leaveForm}
        onCheckKey={checkExternalKey}
        onPreview={onPreview}
        initial={
          activeCourse && {
            ...activeCourse,
            assignments: Object.fromEntries(activeCourse.assignees.map((group) => [group.areaId, group.userIds])),
          }
        }
        onSave={async ({ externalKey, ...fields }) => {
          try {
            if (activeCourse) {
              const update = await request<{
                course: Course;
                recalculatedCount: number;
                preservedCompletedCount: number;
              }>('/admin/courses/' + encodeURIComponent(activeCourse.id), {
                method: 'PATCH',
                body: { ...fields, version: activeCourse.version },
              });
              if (entry.fromReview) {
                location.assign(courseReviewResultUrl(reviewHref, update));
              } else {
                setNotice(courseUpdateNotice(update));
                reloadDetail((value) => value + 1);
                leaveForm();
                reload((value) => value + 1);
              }
              return { status: 200, ...update };
            }
            const created = await request<{ course: Course; generatedTaskCount: number }>('/admin/courses', {
              method: 'POST',
              body: { ...fields, externalKey, businessId },
            });
            setNotice('과정 등록 완료 · 자동 생성 ' + created.generatedTaskCount + '건');
            setMode(undefined);
            reload((value) => value + 1);
            return { status: 201, ...created };
          } catch (cause) {
            return {
              status: 500,
              code: 'INTERNAL_ERROR',
              message: cause instanceof Error ? cause.message : '과정을 저장하지 못했습니다.',
            };
          }
        }}
      />
    );
  }

  return (
    <div className="mx-auto grid max-w-[1664px] gap-6">
      <header className="flex min-h-17.25 flex-wrap items-center justify-between gap-5">
        <div>
          <h1 className="m-0 text-[28px] leading-10.5 font-extrabold">과정·담당자 배정 목록</h1>
          <p className="mt-1.5 mb-0 text-[13px] text-(--ds-secondary)">
            과정 정보와 영역별 담당자 배정을 한곳에서 관리합니다.
          </p>
        </div>
        <div className="flex flex-wrap gap-2.75">
          <button className={secondary + ' px-3.5'} onClick={onImport} disabled={!onImport}>
            <img src={uploadIcon} alt="" />
            CSV로 가져오기
          </button>
          <button
            className={
              control +
              ' border-(--ds-primary) bg-(--ds-primary) px-3.5 text-(--ds-primaryText) hover:bg-(--ds-primaryHover)'
            }
            onClick={() => {
              setSelected(undefined);
              setDetail(undefined);
              setMode('create');
            }}
          >
            <img src={addIcon} alt="" />
            과정 등록
          </button>
        </div>
      </header>
      <section className="grid grid-cols-4 gap-5 max-sm:gap-2" aria-label="과정 현황">
        {[
          { title: '전체 과정', value: counts.ALL, note: '현재 사업', color: '' },
          { title: '운영 중', value: counts.ONGOING, note: '교육 진행', color: 'text-(--ds-danger)' },
          { title: '개강 예정', value: counts.UPCOMING, note: '개강 준비', color: 'text-(--ds-brand)' },
          { title: '담당자 미배정', value: unassigned, note: '배정 필요', color: '' },
        ].map((item) => (
          <div
            key={item.title}
            className="ds-workspace-surface grid gap-2 rounded-xl px-5 py-4 max-sm:px-1.5 max-sm:text-center shadow-(--ds-shadow)"
          >
            <p className="m-0 break-keep text-sm leading-5.25 max-sm:text-[11px] text-(--ds-secondary)">{item.title}</p>
            <div className="flex flex-wrap items-baseline justify-between gap-1 max-sm:justify-center">
              <strong className={'text-[32px] leading-12 ' + item.color}>{result ? item.value : '—'}</strong>
              <span className="text-[13px] text-(--ds-secondary) max-sm:sr-only">{item.note}</span>
            </div>
          </div>
        ))}
      </section>
      {notice && <Alert showIcon type="success" title={notice} />}
      <section
        className="ds-workspace-surface min-h-170.75 min-w-0 rounded-xl border border-(--ds-border) p-6 shadow-(--ds-shadow) max-sm:p-3"
        aria-label="등록 과정"
      >
        <h2 className="m-0 mb-2 font-(family-name:--ds-font-heading) text-lg leading-6.75 font-extrabold">등록 과정</h2>
        <div
          className="flex min-h-12.25 flex-wrap items-end gap-6 border-b border-(--ds-border) pt-2"
          aria-label="과정 상태"
        >
          {statuses.map((item) => (
            <button
              type="button"
              key={item.key}
              aria-pressed={item.key === status}
              className={
                'min-h-10 border-0 border-b-2 border-solid bg-transparent px-2 text-[13px] font-bold ' +
                (item.key === status ? 'border-(--ds-brand)' : 'border-transparent text-(--ds-muted)')
              }
              onClick={() => {
                setStatus(item.key);
                setPage(1);
              }}
            >
              {item.label}
              {result ? ' ' + counts[item.key] : ''}
            </button>
          ))}
        </div>
        <div className="flex flex-wrap items-center gap-3 py-5">
          <Input
            aria-label="과정명 또는 외부 키 검색"
            placeholder="업무 또는 과정명 검색"
            allowClear
            maxLength={200}
            prefix={<img src={searchIcon} alt="" />}
            className="h-9.5 min-w-36 flex-1 rounded-md! bg-(--ds-workspaceSurface)!"
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
              setPage(1);
            }}
          />
          <Dropdown
            trigger={['click']}
            menu={{
              selectable: true,
              selectedKeys: [organization],
              items: [
                { key: '', label: '전체 조직' },
                ...(directory.data?.organizations ?? []).map((item) => ({ key: item.id, label: item.name })),
              ],
              onClick: ({ key }) => {
                setOrganization(key);
                setPage(1);
              },
            }}
          >
            <button type="button" className={secondary}>
              {organization ? directory.data?.organizations.find((item) => item.id === organization)?.name : '필터'}
              <img src={filterIcon} alt="" />
            </button>
          </Dropdown>
          <button
            type="button"
            className={secondary}
            onClick={() => {
              setNewest((value) => !value);
              setPage(1);
            }}
          >
            {newest ? '최신순' : '오래된순'}
            <img src={sortIcon} alt="" className={newest ? undefined : 'rotate-180'} />
          </button>
        </div>
        {error ? (
          <FeedbackState state="error" onRetry={() => reload((value) => value + 1)} />
        ) : !result ? (
          <FeedbackState state="loading" />
        ) : (
          <div className="overflow-hidden rounded-lg border border-(--ds-border)">
            <div className="overflow-x-auto">
              <table className="w-full min-w-255 max-xl:min-w-190 max-[1100px]:min-w-125! table-fixed border-collapse text-left text-[13px] [&_td]:px-6 [&_th]:px-6 max-xl:[&_td]:px-2.5 max-xl:[&_th]:px-2.5">
                <colgroup>
                  <col className="w-[22%] max-[1100px]:w-[26%]" />
                  <col className="w-[23%] max-[1100px]:w-[22%]" />
                  <col className="w-[11%] max-[1100px]:w-[18%]" />
                  <col className="w-[11%] max-[1100px]:w-[14%]" />
                  <col className="w-[11%] max-[1100px]:w-[10%]" />
                  <col className="w-[11%] max-[1100px]:w-[10%]" />
                  <col className="w-[11%] max-[1100px]:w-0" />
                </colgroup>
                <thead className="h-12.5 bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary) in-data-[theme=dark]:text-(--ds-text)">
                  <tr>
                    {['과정명', '기간', '외부키', '배정 담당자', '상태', '완료 / 전체', '관리'].map((label) => (
                      <th
                        key={label}
                        scope="col"
                        className={
                          label === '외부키'
                            ? 'max-[1100px]:hidden'
                            : label === '완료 / 전체'
                              ? 'max-[1100px]:whitespace-nowrap'
                              : undefined
                        }
                      >
                        {label === '완료 / 전체' ? (
                          <>
                            <span className="max-[1100px]:hidden">완료 / 전체</span>
                            <span className="hidden max-[1100px]:inline">완료</span>
                          </>
                        ) : (
                          label
                        )}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {rows.map((row) => {
                    const state = courseStatus(row);
                    const courseUsers = assigneeIds(row);
                    const taskCount = progress?.[row.id];
                    // 유형은 서버 응답값을 우선하고, 없으면 같은 규칙(courseLengthOf)으로 기간에서 판정한다.
                    const lengthType = row.lengthType ?? courseLengthOf(row.startDate, row.endDate);
                    const days = courseDurationDays(row.startDate, row.endDate);
                    return (
                      <tr key={row.id} className="h-16.75 border-t border-(--ds-border)">
                        <td>
                          <strong className="font-bold text-(--ds-text)">{row.name}</strong>
                          <p className="m-0 mt-1 hidden text-[11px] text-(--ds-secondary) max-[1100px]:block">
                            {row.externalKey}
                          </p>
                          <p className="m-0 mt-1 empty:hidden text-[11px] text-(--ds-muted)">
                            {row.assignees
                              .map((group) => directory.data?.areas.find((item) => item.id === group.areaId)?.name)
                              .filter(Boolean)
                              .join(' · ')}
                          </p>
                        </td>
                        <td className="xl:whitespace-nowrap">
                          <span className="whitespace-nowrap">{row.startDate.replaceAll('-', '. ')}. ~</span>{' '}
                          <span className="whitespace-nowrap">{row.endDate.replaceAll('-', '. ')}.</span>
                          {lengthType && days !== undefined && (
                            <p className="m-0 mt-1 text-[11px] text-(--ds-muted)">
                              {courseLengthLabel(lengthType) + ' · ' + days + '일'}
                            </p>
                          )}
                        </td>
                        <td className="text-xs text-(--ds-secondary) max-[1100px]:hidden">{row.externalKey}</td>
                        <td>
                          {courseUsers.length
                            ? courseUsers
                                .map((id) => directory.data?.users[id])
                                .filter(Boolean)
                                .join(' · ') || courseUsers.length + '명'
                            : '미배정'}
                        </td>
                        <td>
                          <StatusTag tone={state === 'ONGOING' ? 'progress' : 'neutral'}>
                            {statuses.find((item) => item.key === state)?.label}
                          </StatusTag>
                        </td>
                        <td className="whitespace-nowrap">
                          {taskCount ? taskCount.done + ' / ' + taskCount.total : '—'}
                        </td>
                        <td>
                          <a
                            className="inline-flex items-center whitespace-nowrap text-xs font-bold text-(--ds-brand)! hover:underline"
                            href={
                              paths.workspace +
                              '?' +
                              queryString({ view: 'task-review', courseId: row.id, business: businessId })
                            }
                            aria-label={row.name + ' 상세 보기'}
                          >
                            상세
                            <img src={detailIcon} alt="" />
                          </a>
                        </td>
                      </tr>
                    );
                  })}
                  {!rows.length && (
                    <tr>
                      <td colSpan={7}>
                        <FeedbackState state="empty" title="조건에 맞는 과정이 없습니다." />
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            <Pagination
              className={
                leaderUi.pagination + ' flex min-h-14 items-center justify-center border-t border-(--ds-border)'
              }
              current={currentPage}
              pageSize={pageSize}
              total={filtered.length}
              showSizeChanger={false}
              onChange={setPage}
            />
          </div>
        )}
      </section>
    </div>
  );
}
