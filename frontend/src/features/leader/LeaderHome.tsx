import { useContext, useState } from 'react';
import { Modal, Pagination, Progress } from 'antd';
import { FeedbackState, useDesignSystem } from '../../shared/design-system/index.ts';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { formatTaskDate } from '../tasks/taskDates.ts';
import type { LeaderDataSource } from './leaderData.ts';
import { LeaderReviews } from './LeaderReviewViews.tsx';
import { LabelContext, useLabels } from './leaderView.tsx';
import { leaderUi as ui } from './leaderUi.ts';
import face from '../../shared/layout/assets/lion-face.png';
import megaphone from '../../shared/layout/assets/megaphone.svg';
import next from '../../shared/layout/assets/arrow-right.svg';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

export function LeaderHome({
  source,
  userName,
  scope,
  onNavigate,
}: {
  source: LeaderDataSource;
  userName: string;
  scope: string;
  onNavigate: (view: string) => void;
}) {
  const { getContainer } = useDesignSystem();
  const [announcementOpen, setAnnouncement] = useState(false);
  const [course, setCourse] = useState<{ id: string; name: string }>();
  const [revision, refresh] = useState(0);
  const home = useAsyncLoad((signal) => source.home(signal), [source, revision]);
  const reviewed = useAsyncLoad((signal) => source.reviews('REVIEWED', 1, signal), [source, revision]);
  const counts = home.data?.counts;
  const courses = home.data?.courseProgress ?? [];
  const announcement = source.presentation?.announcement;
  return (
    <div className="leader-home-page grid gap-6 px-14 py-12 max-[1100px]:px-8 max-[1100px]:py-8 max-sm:px-5 max-sm:py-5 max-sm:gap-4">
      <h1 className="m-0 text-[28px] font-bold leading-10 max-sm:text-2xl max-sm:leading-8 max-sm:break-keep">
        {userName} 님, 오늘도 빛나는 하루!
      </h1>
      <section
        className="flex min-h-[62px] items-center justify-between gap-4 rounded-md max-sm:flex-wrap max-sm:gap-2 bg-(--ds-brandTintOnPage) p-3.5 shadow-(--ds-shadow)"
        aria-label="기간 공지"
      >
        <div className="flex min-w-0 flex-wrap items-center gap-3">
          <img src={megaphone} alt="" />
          <strong className="text-[15px]">{announcement?.title ?? '공지 정보를 확인할 수 없습니다.'}</strong>
          <span className="text-sm text-(--ds-secondary)">
            {announcement && `${announcement.publisher} · ${announcement.period}`}
          </span>
        </div>
        <button
          className={`${ui.link} shrink-0 text-sm`}
          disabled={!announcement}
          onClick={() => setAnnouncement(true)}
        >
          공지 보기
          <img src={next} alt="" />
        </button>
      </section>
      <div className="grid min-w-0 grid-cols-1 items-start gap-7 max-[1100px]:gap-4 sm:max-[1100px]:grid-cols-[minmax(0,38fr)_minmax(0,62fr)] min-[1101px]:grid-cols-[minmax(0,339fr)_minmax(0,682fr)_minmax(0,634fr)]">
        <aside className="grid min-w-0 gap-5">
          <section
            className={`${ui.card} min-h-[286px] overflow-visible !p-0 text-center max-sm:grid max-sm:min-h-0 max-sm:grid-cols-[64px_minmax(0,1fr)] max-sm:items-center max-sm:text-left`}
            aria-label="내 과정"
          >
            <div className="relative h-[86px] rounded-t-2xl bg-(--ds-brand) max-sm:h-16 max-sm:bg-transparent">
              <span className="absolute top-6 left-1/2 flex h-[102px] w-[104px] max-sm:top-1 max-sm:size-13 -translate-x-1/2 items-center justify-center rounded-full border border-solid border-(--ds-border) bg-(--ds-subtle)">
                <span className="relative h-[70px] w-[72px] overflow-hidden max-sm:size-10">
                  <img
                    src={face}
                    alt=""
                    className="absolute top-[-19.45%] left-[-13.12%] h-[141.24%] w-[127.44%] max-w-none"
                  />
                </span>
              </span>
            </div>
            <div className="px-6 pt-[49px] max-sm:p-3">
              <div className="flex flex-wrap items-center justify-center gap-1 max-sm:justify-start">
                <strong className="text-base">{userName}</strong>
                <span className="rounded bg-(--ds-infoBg) px-2 py-[3px] text-xs font-bold text-(--ds-info)">
                  {source.presentation?.workStatus ?? '근무 정보 없음'}
                </span>
              </div>
              <p className="mt-3! text-[13px] text-(--ds-secondary) max-sm:mt-1! max-sm:text-xs">{scope}</p>
              <details className="relative mt-5 text-sm max-sm:mt-2">
                <summary className="flex h-12 cursor-pointer list-none items-center justify-between rounded-lg border border-solid border-(--ds-border) px-3 [&::-webkit-details-marker]:hidden">
                  <span className="text-(--ds-secondary)">담당 과정</span>
                  <strong>{home.data ? `${courses.length}${home.data.hasMore ? '+' : ''}개` : '—'}⌄</strong>
                </summary>
                <div className="absolute top-full right-0 left-0 z-20 mt-1 grid max-h-64 overflow-auto rounded-lg border border-solid border-(--ds-border) bg-(--ds-overlay) p-2 shadow-lg">
                  {courses.length ? (
                    courses.map((item) => (
                      <button
                        key={item.courseId}
                        className="border-0 bg-transparent p-2 text-left text-sm text-(--ds-text) hover:bg-(--ds-subtle)"
                        onClick={() => setCourse({ id: item.courseId, name: item.courseName })}
                      >
                        {item.courseName}
                      </button>
                    ))
                  ) : (
                    <p className="p-2 text-xs">
                      {home.data ? '배정된 과정이 없습니다.' : '과정 정보를 확인할 수 없습니다.'}
                    </p>
                  )}
                </div>
              </details>
            </div>
          </section>
          <div className="flex min-h-20 flex-col justify-center gap-1 rounded-lg bg-(--ds-brandTintOnPage) px-5 py-4">
            <strong className="text-[15px] text-(--ds-danger)">확인 필요</strong>
            <p className="text-sm">
              {counts ? `마감 기한이 지난 업무가 ${counts.overdue}건 있습니다.` : '업무 현황을 조회해 주세요.'}
            </p>
          </div>
          <section
            className={`${ui.card} min-h-[266px] [[data-theme=dark]_&]:border [[data-theme=dark]_&]:border-solid [[data-theme=dark]_&]:border-(--ds-border)`}
          >
            <h2>나의 업무 현황</h2>
            <AsyncLoadState {...home} />
            <dl className="mt-4 grid gap-4 text-sm">
              {[
                ['배정 업무', counts?.total],
                ['미완료', counts ? counts.total - counts.done : undefined],
                ['담당자 확인 대기', counts?.awaitingReview],
                ['담당자 확인 완료', reviewed.data?.totalElements],
              ].map(([label, value]) => (
                <div key={label} className="flex justify-between gap-2">
                  <dt className="text-(--ds-secondary)">{label}</dt>
                  <dd className="m-0 font-bold">{value === undefined ? '—' : `${value}건`}</dd>
                </div>
              ))}
            </dl>
            <button className={`${ui.link} mt-4 float-right`} onClick={() => onNavigate('review')}>
              제출 내용 확인
              <img src={next} alt="" />
            </button>
          </section>
        </aside>
        <LeaderReviews source={source} compact onChanged={() => refresh((value) => value + 1)} />
        <div className="grid min-w-0 grid-cols-1 gap-[22px] sm:max-[1100px]:col-span-2 sm:max-[1100px]:grid-cols-2 sm:max-[1100px]:gap-4">
          <ScopeProgress source={source} kind="organization" revision={revision} onNavigate={onNavigate} />
          <ScopeProgress source={source} kind="area" revision={revision} onNavigate={onNavigate} />
        </div>
      </div>
      <Modal
        open={announcementOpen}
        title={announcement?.title}
        getContainer={getContainer}
        onCancel={() => setAnnouncement(false)}
        footer={
          <button className={ui.button} onClick={() => setAnnouncement(false)}>
            확인
          </button>
        }
      >
        <p className="whitespace-pre-wrap">{announcement?.body}</p>
      </Modal>
      {course && <LeaderCourseDialog source={source} course={course} onClose={() => setCourse(undefined)} />}
    </div>
  );
}

function ScopeProgress({
  source,
  kind,
  revision,
  onNavigate,
}: {
  source: LeaderDataSource;
  kind: 'organization' | 'area';
  revision: number;
  onNavigate: (view: string) => void;
}) {
  const lookup = useContext(LabelContext);
  const labels = useLabels();
  const [orgUnitId, setOrg] = useState(source.defaultScope?.orgUnitId);
  const areaId = source.defaultScope?.areaId;
  const filters = kind === 'organization' ? { orgUnitId } : { orgUnitId, areaId };
  const result = useAsyncLoad((signal) => source.home(signal, filters), [source, kind, orgUnitId, areaId, revision]);
  const counts = result.data?.counts;
  const title =
    kind === 'organization' ? (orgUnitId ? labels.org(orgUnitId) : '조직') : areaId ? labels.area(areaId) : '영역';
  return (
    <section
      className={`${ui.card} h-[325px] rounded-2xl !px-6 !py-4 max-[1100px]:h-auto max-[1100px]:flex max-[1100px]:flex-col`}
    >
      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 className="min-w-0 max-[1100px]:text-base!">{title} 업무 진행률</h2>
        <button
          className={`${ui.link} shrink-0 whitespace-nowrap max-[1100px]:text-xs`}
          onClick={() => onNavigate('review')}
        >
          업무 전체 확인
          <img src={next} alt="" />
        </button>
      </div>
      <div className="relative grid h-[258px] max-[1100px]:h-auto max-[1100px]:min-h-[258px] max-[1100px]:flex-1 content-center justify-items-center gap-3 rounded-xl border border-solid border-(--ds-border) px-3 py-4">
        {kind === 'area' && (
          <select
            className="absolute top-4 left-3 h-9 max-w-[50%] max-[1100px]:static max-[1100px]:justify-self-start max-[1100px]:max-w-full rounded-lg border border-solid border-(--ds-border) ds-workspace-surface px-3 text-xs text-(--ds-text)"
            aria-label="진행률 조직"
            value={orgUnitId ?? ''}
            onChange={(event) => setOrg(event.target.value || undefined)}
          >
            <option value="">전체 조직</option>
            {lookup.organizations.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name}
              </option>
            ))}
          </select>
        )}
        <AsyncLoadState {...result} />
        {counts && (
          <>
            <div className="flex size-[154px] items-center justify-center">
              <Progress
                type="circle"
                size={127}
                strokeWidth={13}
                percent={counts.total ? Math.round((counts.done / counts.total) * 100) : 0}
                strokeColor="var(--ds-chartAccent)"
                railColor="var(--ds-track)"
                format={(percent) => (
                  <span className="grid gap-0.5">
                    <strong className="text-xl leading-6">{percent}%</strong>
                    <span className="text-[11px] leading-[14px] text-(--ds-secondary)">완료</span>
                  </span>
                )}
              />
            </div>
            <div className="grid w-full grid-cols-2 border-0 border-t border-solid border-(--ds-border) pt-2.5 text-center">
              <span className="grid gap-0.5 text-xs text-(--ds-secondary)">
                완료<strong className="text-[15px] text-(--ds-text)">{counts.done}건</strong>
              </span>
              <span className="grid gap-0.5 text-xs text-(--ds-secondary)">
                미완료<strong className="text-[15px] text-(--ds-link)">{counts.total - counts.done}건</strong>
              </span>
            </div>
          </>
        )}
      </div>
    </section>
  );
}

function LeaderCourseDialog({
  source,
  course,
  onClose,
}: {
  source: LeaderDataSource;
  course: { id: string; name: string };
  onClose: () => void;
}) {
  const { getContainer } = useDesignSystem();
  const [page, setPage] = useState(1);
  const [taskId, setTaskId] = useState<string>();
  const result = useAsyncLoad((signal) => source.courseTasks(course.id, page, signal), [source, course.id, page]);
  return (
    <Modal
      open
      centered
      width={800}
      title={course.name}
      getContainer={getContainer}
      onCancel={onClose}
      footer={
        <button className={ui.button} onClick={onClose}>
          닫기
        </button>
      }
    >
      <AsyncLoadState {...result} />
      {result.data &&
        (result.data.items.length ? (
          <>
            <div className="overflow-x-auto">
              <table className={ui.table}>
                <thead>
                  <tr>
                    <th>업무</th>
                    <th>마감일</th>
                    <th>상태</th>
                    <th>상세</th>
                  </tr>
                </thead>
                <tbody>
                  {result.data.items.map((task) => (
                    <tr key={task.id}>
                      <td>{task.title}</td>
                      <td>{task.dueDate ? formatTaskDate(task.dueDate) : '마감 없음'}</td>
                      <td>{task.status}</td>
                      <td>
                        <button className={ui.link} onClick={() => setTaskId(task.id)}>
                          상세 보기
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              className="mt-4 flex justify-center"
              current={page}
              pageSize={6}
              total={result.data.totalElements}
              showSizeChanger={false}
              onChange={setPage}
            />
          </>
        ) : (
          <FeedbackState state="empty" title="표시할 업무가 없습니다." />
        ))}
      {taskId && <LeaderTaskDetail source={source} taskId={taskId} onClose={() => setTaskId(undefined)} />}
    </Modal>
  );
}
function LeaderTaskDetail({
  source,
  taskId,
  onClose,
}: {
  source: LeaderDataSource;
  taskId: string;
  onClose: () => void;
}) {
  const detail = useAsyncLoad((signal) => source.detail(taskId, signal), [source, taskId]);
  return (
    <>
      <AsyncLoadState {...detail} />
      <TaskDetailDialog task={detail.data?.task} onClose={onClose} />
    </>
  );
}
