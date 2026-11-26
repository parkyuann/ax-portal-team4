import { LeaderIcon } from './LeaderIcon.tsx';
import { useRef, useState, type ReactNode } from 'react';
import { Alert, Modal, Pagination } from 'antd';
import { ApiError } from '../../shared/api/http.ts';
import { FeedbackState, StatusTag, useDesignSystem, useMediaQuery } from '../../shared/design-system/index.ts';
import { formatTaskTimestamp } from '../tasks/taskDates.ts';
import type { LeaderDataSource, ReviewRow, ReviewTab } from './leaderData.ts';
import { LeaderAvatar, LeaderBadge, useLabels } from './leaderView.tsx';
import { leaderUi as ui } from './leaderUi.ts';
import editIcon from './assets/review/edit.svg';
import nextIcon from './assets/review/next.svg';
import infoIcon from './assets/review/figma-info.svg';
import historyIcon from './assets/review/history.svg';
import backIcon from './assets/review/back.svg';
import searchIcon from './assets/review/search.svg';
import userIcon from './assets/review/user.svg';
import courseIcon from './assets/review/course.svg';
import sortIcon from './assets/review/sort.svg';
import cancelWarningIcon from './assets/review/cancel-warning.svg';
import previousPageIcon from './assets/review/previous-page.svg';
import nextPageIcon from './assets/review/next-page.svg';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

type AdminReviewOptions = {
  course: string;
  setCourse: (id: string) => void;
  courses: { id: string; name: string; orgUnitId?: string | null }[];
  counts?: Partial<Record<ReviewTab, number>>;
  cancel: (id: string, version: number, memo: string, key: string) => Promise<unknown>;
  /** 머리글 아래에 보일 선택 과정 요약(관리자 업무 확인). */
  summary?: ReactNode;
};

const tabs = [
  ['PENDING', '확인 대기'],
  ['REVIEWED', '확인 완료'],
  ['CANCEL', '확인 취소'],
] as const;

function ReviewAvatar() {
  return (
    <span className="inline-flex size-5 shrink-0 items-center justify-center rounded-full bg-(--ds-border)">
      <img src={userIcon} alt="" />
    </span>
  );
}

function logLabel(row: ReviewRow) {
  return row.log.action === 'CANCEL'
    ? '확인 취소'
    : row.log.action === 'REVIEW' || row.log.reviewedAt
      ? '확인 완료'
      : '확인 대기';
}

export function LeaderReviews({
  source,
  compact = false,
  admin,
  scope,
  onChanged,
}: {
  source: LeaderDataSource;
  compact?: boolean;
  admin?: AdminReviewOptions;
  scope?: string;
  onChanged?: () => void;
}) {
  const labels = useLabels();
  const { getContainer } = useDesignSystem();
  const [tab, setTab] = useState<ReviewTab>('PENDING');
  const [page, setPage] = useState(1);
  const [query, setQuery] = useState('');
  const [localCourse, setLocalCourse] = useState('');
  const course = admin?.course ?? localCourse;
  const setCourse = admin?.setCourse ?? setLocalCourse;
  const [descending, setDescending] = useState(true);
  const [selected, select] = useState<ReviewRow>();
  const [notice, setNotice] = useState('');
  const result = useAsyncLoad(
    (signal) => source.reviews(tab, page, signal, admin && course ? course : undefined),
    [source, tab, page, admin ? course : undefined],
  );
  const counts = useAsyncLoad(
    (signal) =>
      !admin && !compact ? (source.reviewCounts?.(signal) ?? Promise.resolve(undefined)) : Promise.resolve(undefined),
    [source, Boolean(admin), compact],
  );
  const leaderPage = !admin && !compact;
  const completedTab = tab === 'REVIEWED';
  const scopeName =
    [
      source.defaultScope?.orgUnitId && labels.org(source.defaultScope.orgUnitId),
      source.defaultScope?.areaId && labels.area(source.defaultScope.areaId),
    ]
      .filter(Boolean)
      .join(' · ') ||
    scope ||
    '현재 조직·영역';
  const courseLookup = new Map(admin?.courses.map((item) => [item.id, item]));
  const rows = (result.data?.items ?? [])
    .filter(
      (row) =>
        (admin || !course || row.task.course === course) &&
        `${row.task.title} ${row.task.course} ${row.log.actor.name}`.toLowerCase().includes(query.trim().toLowerCase()),
    )
    .sort((a, b) => (descending ? -1 : 1) * (Date.parse(a.log.createdAt) - Date.parse(b.log.createdAt)));
  function changed() {
    select(undefined);
    setNotice('확인 결과를 저장했습니다.');
    if (page > 1 && result.data?.items.length === 1) setPage(page - 1);
    else result.retry();
    counts.retry();
    onChanged?.();
  }
  // 옆 패널을 둘 폭이 없으면 목록 아래로 밀리지 않게 상세를 팝업으로 연다.
  const sidePanel = useMediaQuery(leaderPage && completedTab ? '(min-width: 1350px)' : '(min-width: 1150px)');
  const panel = selected && (
    <ReviewPanel
      key={selected.log.id}
      source={source}
      record={selected}
      standalone={compact}
      cancel={admin?.cancel ?? (leaderPage ? source.cancel : undefined)}
      leaderPage={leaderPage}
      openCancellation={leaderPage && completedTab}
      onClose={() => select(undefined)}
      onChanged={changed}
    />
  );

  if (compact)
    return (
      <>
        <section
          className={`${ui.card} min-w-0 h-[672px] overflow-y-auto rounded-2xl max-sm:h-auto max-sm:max-h-[70svh] max-sm:p-4`}
          aria-label="검토 목록"
        >
          <div className="mb-4 flex items-center justify-between gap-3">
            <h2>검토 목록</h2>
            <LeaderBadge>확인 대기 {result.data?.totalElements ?? '—'}</LeaderBadge>
          </div>
          <AsyncLoadState {...result} />
          {notice && <Alert className="mb-4" type="success" title={notice} closable />}
          {result.data &&
            (rows.length ? (
              <ul className="m-0 list-none p-0">
                {rows.slice(0, 3).map((row) => (
                  <li key={row.log.id} className="grid gap-2 border-0 border-t border-solid border-(--ds-border) py-4">
                    <div className="flex items-start justify-between gap-2">
                      <div className="grid min-w-0 gap-2">
                        <span className="flex items-center gap-1 text-[13px] font-semibold">
                          <LeaderAvatar />
                          {row.log.actor.name}
                        </span>
                        <p className="flex flex-wrap items-baseline gap-2 text-[13px] font-semibold">
                          {row.task.title}
                          <span className="text-[11px] font-normal text-(--ds-secondary)">{row.task.course}</span>
                        </p>
                      </div>
                      <button type="button" className={`${ui.link} shrink-0 text-[11px]`} onClick={() => select(row)}>
                        검토·확인 →
                      </button>
                    </div>
                    <div className="grid gap-3 rounded-md bg-(--ds-brandTintOnSurface) p-2.5 text-[11px] leading-[17px]">
                      <p className="whitespace-pre-wrap wrap-anywhere">{row.log.memo || '제출 메모 없음'}</p>
                      <time className="text-(--ds-muted)" dateTime={row.log.createdAt}>
                        {formatTaskTimestamp(row.log.createdAt)} · 완료 제출
                      </time>
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <FeedbackState state="empty" title="검토할 제출 메모가 없습니다." />
            ))}
        </section>
        <Modal
          open={Boolean(selected)}
          getContainer={getContainer}
          width={410}
          onCancel={() => select(undefined)}
          footer={null}
          closable={false}
          className={ui.modal}
        >
          {panel}
        </Modal>
      </>
    );

  return (
    <div className="leader-review-page grid gap-6 px-[100px] py-9 max-[1400px]:px-10 max-[1100px]:px-8 max-sm:px-5 max-sm:py-5">
      <header className="flex min-h-[116px] flex-col justify-center gap-1.5 rounded-2xl bg-(--ds-brandTintOnSurface) p-6">
        <h1 className="m-0 font-(family-name:--ds-font-heading) text-[28px] font-extrabold leading-[42px]">
          {admin ? (admin.courses.find((item) => item.id === course)?.name ?? '할 일 관리') : '담당자 업무 관리'}
        </h1>
        <p className="text-[13px] text-(--ds-secondary)">
          {admin
            ? '과정별 담당자, 리더의 완료 내역과 제출 메모를 확인합니다.'
            : '담당자의 완료 내역과 제출 메모를 확인합니다.'}
        </p>
      </header>
      {admin?.summary}
      {!admin && (
        <p className="flex items-center min-h-5 gap-2 px-3.5 text-[13px] leading-[19.5px]">
          <img src={infoIcon} alt="" />
          <span>{scopeName} 범위만 승인할 수 있습니다. 다른 조직의 데이터와 메모는 조회되지 않습니다.</span>
        </p>
      )}
      <div
        className={`grid items-start gap-6 ${selected && sidePanel ? (leaderPage && completedTab ? 'min-[1350px]:grid-cols-[minmax(0,1fr)_580px]' : admin && completedTab ? 'min-[1150px]:grid-cols-[minmax(0,1fr)_minmax(0,35.7%)]' : 'min-[1150px]:grid-cols-[minmax(0,998fr)_minmax(0,600fr)]') : ''}`}
      >
        <section
          className={`${ui.card} ${leaderPage ? 'min-h-[653px] py-0!' : 'min-h-[650px] pt-0!'}`}
          aria-label="완료 확인 목록"
        >
          <div
            className="mb-5 flex flex-wrap gap-6 border-0 border-b border-solid border-(--ds-border) pt-2"
            aria-label="확인 상태"
          >
            {tabs.map(([value, label]) => (
              <button
                type="button"
                key={value}
                aria-pressed={tab === value}
                className={`min-h-10 border-0 border-solid bg-transparent px-2 ${leaderPage ? 'text-sm' : 'text-[13px]'} ${tab === value ? 'border-b-[3px] border-(--ds-brand) font-bold text-(--ds-text)' : 'border-b-2 border-transparent font-semibold text-(--ds-disabled)'}`}
                onClick={() => {
                  setNotice('');
                  setTab(value);
                  setPage(1);
                  select(undefined);
                  setQuery('');
                  if (!admin) setCourse('');
                }}
              >
                {label}
                <span className="ml-1 tabular-nums">
                  {(tab === value ? result.data?.totalElements : undefined) ??
                    admin?.counts?.[value] ??
                    counts.data?.[value]}
                </span>
              </button>
            ))}
            {leaderPage && (tab === 'CANCEL' || tab === 'ALL') && (
              <details className="ml-auto self-center text-xs text-(--ds-secondary)">
                <summary className="cursor-pointer">처리 기록</summary>
                <button
                  className={ui.link}
                  onClick={() => {
                    setTab('ALL');
                    setPage(1);
                    select(undefined);
                  }}
                >
                  전체 처리 기록
                </button>
              </details>
            )}
          </div>
          <div className="mb-5 flex flex-wrap gap-3">
            <label
              className={`${ui.control} [[data-theme=dark]_&]:bg-(--ds-subtle) flex min-w-0 items-center gap-2.5 [&_img]:size-[22px] ${selected ? 'flex-1' : 'w-[176px]'}`}
            >
              {leaderPage ? (
                <img className="shrink-0 [[data-theme=dark]_&]:brightness-150" src={searchIcon} alt="" />
              ) : (
                <LeaderIcon name="search" />
              )}
              <input
                className="w-full min-w-0 border-0 bg-transparent p-0 text-sm text-(--ds-text) outline-none placeholder:text-(--ds-secondary)"
                aria-label="업무 검색"
                placeholder="업무 또는 과정명 검색"
                title="현재 페이지 내 검색"
                maxLength={200}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </label>
            <div className="relative max-w-full">
              <select
                className={`${ui.control} ${leaderPage ? 'w-[100px] appearance-none truncate rounded-lg pr-8 font-semibold' : ''}`}
                aria-label="과정 필터"
                title={admin ? undefined : '현재 페이지 내 과정 필터'}
                value={course}
                onChange={(e) => {
                  setCourse(e.target.value);
                  if (admin) {
                    setPage(1);
                    select(undefined);
                  }
                }}
              >
                <option value="">전체 과정</option>
                {admin
                  ? admin.courses.map((item) => (
                      <option key={item.id} value={item.id}>
                        {item.name}
                      </option>
                    ))
                  : [...new Set(result.data?.items.map((row) => row.task.course))].map((value) => (
                      <option key={value}>{value}</option>
                    ))}
              </select>
              {leaderPage && (
                <img
                  className="pointer-events-none absolute top-1/2 right-2 -translate-y-1/2 [[data-theme=dark]_&]:invert"
                  src={courseIcon}
                  alt=""
                />
              )}
            </div>
            <button
              className={`${ui.button} ${leaderPage ? 'gap-0 px-3 text-[13px]!' : ''}`}
              aria-label={descending ? '제출일 최신순' : '제출일 오래된순'}
              type="button"
              onClick={() => setDescending((value) => !value)}
            >
              제출일 {descending ? '최신순' : '오래된순'}
              {leaderPage ? (
                <img
                  className={`[[data-theme=dark]_&]:invert ${descending ? '' : 'rotate-180'}`}
                  src={sortIcon}
                  alt=""
                />
              ) : (
                <span aria-hidden="true">{descending ? '↓' : '↑'}</span>
              )}
            </button>
            {(query || course) && (
              <button
                className={ui.link}
                onClick={() => {
                  setQuery('');
                  setCourse('');
                  if (admin) {
                    setPage(1);
                    select(undefined);
                  }
                }}
              >
                초기화
              </button>
            )}
          </div>
          {notice && <Alert type="success" className="mb-4" title={notice} closable onClose={() => setNotice('')} />}
          <AsyncLoadState {...result} />
          {result.data &&
            (rows.length ? (
              <div className="overflow-x-auto rounded-xl border border-solid border-(--ds-border)">
                <table className={`${ui.table} max-[1100px]:min-w-[500px]!`}>
                  <colgroup>
                    <col
                      className={
                        leaderPage
                          ? selected && completedTab
                            ? 'w-[40%]'
                            : selected
                              ? 'w-[34%]'
                              : 'w-[33%]'
                          : admin && !selected
                            ? 'w-[34%]'
                            : 'w-[35%]'
                      }
                    />
                    <col className={leaderPage && selected && completedTab ? 'w-[11%]' : 'w-[15%]'} />
                    <col className="w-[16%]" />
                    <col className={leaderPage && selected && completedTab ? 'w-[15%]' : 'w-[17%]'} />
                    <col className="w-[13%]" />
                    <col className="w-[4%] max-xl:w-12" />
                  </colgroup>
                  <thead>
                    <tr>
                      <th>업무 / 과정</th>
                      <th>{admin ? '제출자' : '담당자'}</th>
                      <th>조직 / 영역</th>
                      <th>제출일시</th>
                      <th>완료 상태</th>
                      <th aria-label="상세" />
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((row) => (
                      <tr
                        key={row.log.id}
                        className={`h-[72px] ${!leaderPage && selected?.log.id === row.log.id ? 'bg-(--ds-subtle)' : ''}`}
                      >
                        <td>
                          <button
                            type="button"
                            className="flex w-full items-center gap-4 max-[1100px]:gap-2 border-0 bg-transparent p-0 text-left text-(--ds-text)"
                            onClick={() => select(row)}
                          >
                            <img className="size-6 shrink-0" src={editIcon} alt="" />
                            <span className="grid min-w-0 gap-1">
                              <strong
                                className={
                                  leaderPage
                                    ? 'truncate text-sm max-[1100px]:line-clamp-2 max-[1100px]:whitespace-normal'
                                    : 'text-[13px]'
                                }
                                title={row.task.title}
                              >
                                {row.task.title}
                              </strong>
                              <span
                                className={`text-(--ds-muted) ${leaderPage ? 'truncate text-xs' : 'text-[11px]'}`}
                                title={row.task.course}
                              >
                                {row.task.course}
                              </span>
                            </span>
                          </button>
                        </td>
                        <td>
                          <span className="flex items-center gap-1 whitespace-nowrap text-[13px] font-semibold">
                            {leaderPage ? <ReviewAvatar /> : <LeaderAvatar />}
                            {row.log.actor.name}
                          </span>
                        </td>
                        <td className="text-(--ds-muted)">
                          {courseLookup.get(row.log.courseId)?.orgUnitId &&
                            `${labels.org(courseLookup.get(row.log.courseId)?.orgUnitId ?? null)} / `}
                          {labels.area(row.task.area)}
                        </td>
                        <td className="text-(--ds-muted)">
                          <time dateTime={row.log.createdAt}>{formatTaskTimestamp(row.log.createdAt)}</time>
                        </td>
                        <td>
                          {completedTab ? (
                            <StatusTag tone="success">완료</StatusTag>
                          ) : (
                            <LeaderBadge danger={row.log.action === 'CANCEL'}>{logLabel(row)}</LeaderBadge>
                          )}
                        </td>
                        <td className={leaderPage ? 'px-0!' : 'px-1!'}>
                          <button
                            className={`${ui.back} ${leaderPage ? 'mx-auto [&_img]:size-5' : ''}`}
                            aria-label={`${row.task.title} 제출 상세 보기`}
                            onClick={() => select(row)}
                          >
                            <img src={nextIcon} alt="" />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <FeedbackState state="empty" title="조건에 맞는 제출 내역이 없습니다." />
            ))}
          {result.data && (
            <Pagination
              className={`${ui.pagination} flex min-h-[52px] items-center justify-center ${leaderPage ? '[&_.ant-pagination-item]:m-0! [&_.ant-pagination-item_a]:px-0! [&_.ant-pagination-item_a]:font-bold [&_.ant-pagination-item_a]:text-(--ds-disabled)! [&_.ant-pagination-item-active_a]:text-(--ds-text)! [&_.ant-pagination-next]:m-0! [&_.ant-pagination-prev]:m-0! [&_.ant-pagination-next]:min-w-6! [&_.ant-pagination-prev]:min-w-6!' : ''}`}
              current={page}
              pageSize={6}
              total={result.data.totalElements}
              showSizeChanger={false}
              itemRender={
                leaderPage
                  ? (_, type, original) =>
                      type === 'prev' || type === 'next' ? (
                        <button
                          type="button"
                          aria-label={type === 'prev' ? '이전 페이지' : '다음 페이지'}
                          className="grid size-6 place-items-center border-0 bg-transparent p-0 [[data-theme=dark]_&]:invert"
                          disabled={type === 'prev' ? page <= 1 : page >= (result.data?.totalPages ?? 0)}
                        >
                          <img src={type === 'prev' ? previousPageIcon : nextPageIcon} alt="" />
                        </button>
                      ) : (
                        original
                      )
                  : undefined
              }
              onChange={(value) => {
                setPage(value);
                select(undefined);
              }}
            />
          )}
        </section>
        {selected && sidePanel && (
          <section
            className={`${ui.card} ${leaderPage && completedTab ? 'rounded-2xl p-8!' : 'min-h-[650px]'} ${admin && completedTab ? 'rounded-2xl p-8!' : ''}`}
            aria-label="제출 메모 검토"
          >
            {panel}
          </section>
        )}
      </div>
      <Modal
        open={Boolean(selected) && !sidePanel}
        getContainer={getContainer}
        width={completedTab ? 600 : 480}
        centered
        onCancel={() => select(undefined)}
        footer={null}
        closable={false}
        destroyOnHidden
        className={ui.modal}
      >
        {!sidePanel && panel}
      </Modal>
    </div>
  );
}

export function ReviewPanel({
  standalone = false,
  leaderPage = false,
  openCancellation = false,
  cancel,
  source,
  record,
  onClose,
  onChanged,
}: {
  source: LeaderDataSource;
  record: ReviewRow;
  standalone?: boolean;
  leaderPage?: boolean;
  openCancellation?: boolean;
  cancel?: AdminReviewOptions['cancel'];
  onClose: () => void;
  onChanged: () => void;
}) {
  const labels = useLabels();
  const detail = useAsyncLoad((signal) => source.detail(record.task.id, signal), [source, record.task.id]);
  const [cancelOpen, setCancelOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const lock = useRef(false);
  const key = useRef(crypto.randomUUID());
  const task = detail.data?.task;
  const latest = task?.logs
    ?.filter((log) => log.action === 'COMPLETE')
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))[0];
  const canReview =
    record.log.action === 'COMPLETE' &&
    latest?.id === record.log.id &&
    task?.status === '승인 대기' &&
    task.needsReview !== false &&
    task.permissions?.canReview !== false;
  const canCancel = Boolean(cancel && latest?.id === record.log.id && task?.permissions?.canCancel);
  const showCancellation = cancelOpen || (openCancellation && canCancel);
  async function confirm() {
    if (!detail.data || lock.current || (showCancellation ? !canCancel || !reason.trim() : !canReview)) return;
    lock.current = true;
    setSaving(true);
    setError('');
    try {
      if (showCancellation && cancel) await cancel(record.task.id, detail.data.version, reason.trim(), key.current);
      else await source.review(record.task.id, detail.data.version, key.current);
      onChanged();
    } catch (error) {
      setError(error instanceof Error ? error.message : '저장하지 못했습니다.');
      if (error instanceof ApiError && error.status === 409) {
        detail.retry();
        key.current = crypto.randomUUID();
      }
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }
  function closeCancel() {
    if (openCancellation) {
      onClose();
      return;
    }
    setCancelOpen(false);
    setError('');
  }

  if (showCancellation)
    return (
      <form
        className="grid gap-5"
        onSubmit={(event) => {
          event.preventDefault();
          void confirm();
        }}
      >
        <button
          type="button"
          className={ui.back}
          disabled={saving}
          aria-label={openCancellation ? '완료 취소 닫기' : '검토로 돌아가기'}
          onClick={closeCancel}
        >
          {leaderPage ? (
            <img className="[[data-theme=dark]_&]:invert" src={backIcon} alt="" />
          ) : (
            <LeaderIcon name="back" />
          )}
        </button>
        <div className="grid gap-3">
          <div className="grid gap-2">
            <h2 className="text-[22px]! leading-[33px]">완료 처리를 취소할까요?</h2>
            <p className="text-[13px] leading-[19.5px] text-(--ds-secondary)">
              {record.task.title} · {record.task.course}
            </p>
          </div>
          <StatusTag tone="success">완료</StatusTag>
          <div className="flex items-center gap-2.5 rounded-md bg-(--ds-dangerBg) p-3.5 text-[13px] leading-[19.5px]">
            <img className="shrink-0" src={cancelWarningIcon} alt="" />
            <p>
              완료를 취소하면 확인이 자동 해제됩니다.
              <br />
              담당자가 다시 완료 제출 후 리더의 재승인이 필요합니다.
            </p>
          </div>
        </div>
        <label className="grid gap-2 text-[13px] font-bold">
          취소 사유
          <textarea
            className="min-h-[88px] w-full resize-y rounded-md border border-(--ds-border) bg-(--ds-workspaceSurface) p-3 text-sm font-normal [font-family:inherit] text-(--ds-text)"
            maxLength={1000}
            required
            disabled={saving}
            value={reason}
            onChange={(event) => {
              setReason(event.target.value);
              key.current = crypto.randomUUID();
            }}
          />
        </label>
        <div className="grid gap-3 rounded-lg bg-(--ds-subtle) p-5 text-[13px] leading-5">
          <strong className="flex items-center gap-1">
            <img className="size-5" src={historyIcon} alt="" />
            기존 메모와 승인 이력은 삭제되지 않습니다
          </strong>
          <div className="grid gap-2">
            <p>
              {formatTaskTimestamp(record.log.createdAt)} · {record.log.actor.name} · 완료 및 메모 제출
            </p>
            {record.log.memo && (
              <p className="whitespace-pre-wrap wrap-anywhere text-xs text-(--ds-secondary)">“{record.log.memo}”</p>
            )}
          </div>
          {task?.logs
            ?.filter((log) => log.action === 'REVIEW' && log.createdAt === task.reviewedAt)
            .map((log) => (
              <p key={log.id}>
                {formatTaskTimestamp(log.createdAt)} · {log.actor.name} · 리더 확인
              </p>
            ))}
          <p className="text-(--ds-danger)">취소 후 · 진행 중으로 변경 / 승인 자동 해제 / 사유 저장</p>
        </div>
        {error && <Alert type="error" title={error} />}
        <AsyncLoadState {...detail} />
        <div className="flex justify-end gap-4">
          <button type="button" className={`${ui.button} w-16`} disabled={saving} onClick={closeCancel}>
            아니오
          </button>
          <button
            type="submit"
            className={ui.button + ' min-w-20 border-(--ds-danger)! text-(--ds-danger)!'}
            disabled={saving || !canCancel || !reason.trim()}
          >
            {saving ? '저장 중…' : '완료 취소'}
          </button>
        </div>
      </form>
    );

  return (
    <div className="grid gap-6">
      <button className={ui.back} disabled={saving} aria-label="검토 닫기" onClick={onClose}>
        {leaderPage ? (
          <img className="[[data-theme=dark]_&]:invert" src={backIcon} alt="" />
        ) : (
          <LeaderIcon name="back" />
        )}
      </button>
      <div className="flex items-center justify-between gap-3">
        <h2 className="m-0 text-lg font-bold">제출 메모 검토</h2>
        <span className="min-w-0 truncate text-xs text-(--ds-secondary)" title={record.task.id}>
          {record.task.id}
        </span>
      </div>
      <AsyncLoadState {...detail} />
      {error && <Alert type="error" title={error} />}
      {task && (
        <div className="grid gap-3">
          <StatusTag tone={task.reviewedAt ? 'success' : task.status === '승인 대기' ? 'progress' : 'danger'}>
            {task.reviewedAt ? '확인 완료' : task.status === '승인 대기' ? '확인 대기' : '확인 취소'}
          </StatusTag>
          <h3 className="m-0 font-(family-name:--ds-font-heading) text-xl leading-[30px] font-extrabold">
            {task.title}
          </h3>
          <p className="text-[13px] text-(--ds-secondary)">
            {task.course} · {labels.area(task.area)}
          </p>
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="flex items-center gap-2 font-bold">
              {leaderPage ? <ReviewAvatar /> : <LeaderAvatar />}
              {record.log.actor.name}
            </span>
            <time className="text-(--ds-muted)" dateTime={record.log.createdAt}>
              {formatTaskTimestamp(record.log.createdAt)}
            </time>
          </div>
          <div
            className={`grid gap-2.5 rounded-lg ${leaderPage ? '' : 'border border-solid border-(--ds-border)'} ${standalone ? 'bg-(--ds-workspaceSurface)' : 'bg-(--ds-subtle)'} p-5`}
          >
            <strong className="text-xs">{record.log.action === 'CANCEL' ? '완료 취소 사유' : '완료 제출 메모'}</strong>
            <p className="whitespace-pre-wrap text-sm leading-[21px] wrap-anywhere">
              {record.log.memo || '제출 메모 없음'}
            </p>
          </div>
          <p className="text-xs text-(--ds-secondary)">
            확인하면 담당자의 완료 내역이 확정됩니다.
            <br />
            완료 취소 시 확인이 해제되며 이력은 보존됩니다.
          </p>
          {canReview ? (
            <button
              className={`${ui.primary} mt-2 h-[38px]! w-[121px] justify-self-end`}
              disabled={saving}
              onClick={confirm}
            >
              {saving ? '저장 중…' : '확인 완료'}
            </button>
          ) : canCancel ? (
            <button
              type="button"
              className={`${ui.button} justify-self-end border-(--ds-danger)! text-(--ds-danger)`}
              onClick={() => {
                setError('');
                key.current = crypto.randomUUID();
                setCancelOpen(true);
              }}
            >
              완료 취소
            </button>
          ) : (
            <p className="text-xs text-(--ds-muted)" role="status">
              현재 상태 또는 권한으로 확인할 수 없습니다.
            </p>
          )}
          {(!cancel || !canReview) && (
            <details className="mt-2 text-xs text-(--ds-secondary)">
              <summary className="cursor-pointer">처리 이력</summary>
              <ol className="grid gap-3 pl-5">
                {task.logs?.map((log) => (
                  <li key={log.id}>
                    {log.action === 'REVIEW' ? '리더 확인' : log.action === 'CANCEL' ? '완료 취소' : '완료 제출'} ·{' '}
                    {log.actor.name} · {formatTaskTimestamp(log.createdAt)}
                    <p className="whitespace-pre-wrap wrap-anywhere">{log.memo}</p>
                  </li>
                ))}
              </ol>
            </details>
          )}
        </div>
      )}
    </div>
  );
}
