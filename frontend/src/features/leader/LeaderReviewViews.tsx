import { LeaderIcon } from './LeaderIcon.tsx';
import { useRef, useState } from "react";
import { Alert, Modal, Pagination } from "antd";
import { ApiError } from "../auth/authApi.ts";
import {
  FeedbackState,
  useDesignSystem,
} from "../../shared/design-system/index.ts";
import { formatTaskTimestamp } from "../tasks/taskDates.ts";
import type { LeaderDataSource, ReviewRow, ReviewTab } from "./leaderData.ts";
import {
  LeaderAvatar,
  LeaderBadge,
  LeaderLoadState,
  useLabels,
  useLeaderLoad,
} from "./leaderView.tsx";
import { leaderUi as ui } from "./leaderUi.ts";
import editIcon from "./assets/edit.svg";
import nextIcon from "./assets/next.svg";
import infoIcon from "./assets/info.svg";

const tabs = [
  ["PENDING", "확인 대기"],
  ["REVIEWED", "확인 완료"],
  ["CANCEL", "확인 취소"],
] as const;
function logLabel(row: ReviewRow) {
  return row.log.action === "CANCEL"
    ? "확인 취소"
    : row.log.action === "REVIEW" || row.log.reviewedAt
      ? "확인 완료"
      : "확인 대기";
}

export function LeaderReviews({
  source,
  compact = false,
  scope,
  onChanged,
}: {
  source: LeaderDataSource;
  compact?: boolean;
  scope?: string;
  onChanged?: () => void;
}) {
  const labels = useLabels();
  const { getContainer } = useDesignSystem();
  const [tab, setTab] = useState<ReviewTab>("PENDING");
  const [page, setPage] = useState(1);
  const [query, setQuery] = useState("");
  const [course, setCourse] = useState("");
  const [descending, setDescending] = useState(true);
  const [selected, select] = useState<ReviewRow>();
  const [notice, setNotice] = useState("");
  const result = useLeaderLoad(
    (signal) => source.reviews(tab, page, signal),
    [source, tab, page],
  );
  const rows = (result.data?.items ?? [])
    .filter(
      (row) =>
        (!course || row.task.course === course) &&
        `${row.task.title} ${row.task.course} ${row.log.actor.name}`
          .toLowerCase()
          .includes(query.trim().toLowerCase()),
    )
    .sort(
      (a, b) =>
        (descending ? -1 : 1) *
        (Date.parse(a.log.createdAt) - Date.parse(b.log.createdAt)),
    );
  function changed() {
    select(undefined);
    setNotice("확인 결과를 저장했습니다.");
    result.retry();
    onChanged?.();
  }
  const panel = selected && (
    <ReviewPanel
      key={selected.log.id}
      source={source}
      record={selected}
      standalone={compact}
      onClose={() => select(undefined)}
      onChanged={changed}
    />
  );

  if (compact)
    return (
      <>
        <section
          className={`${ui.card} h-[672px] overflow-y-auto rounded-2xl`}
          aria-label="검토 목록"
        >
          <div className="mb-4 flex items-center justify-between gap-3">
            <h2>검토 목록</h2>
            <LeaderBadge>
              확인 대기 {result.data?.totalElements ?? "—"}
            </LeaderBadge>
          </div>
          <LeaderLoadState {...result} />
          {notice && (
            <Alert className="mb-4" type="success" title={notice} closable />
          )}
          {result.data &&
            (rows.length ? (
              <ul className="m-0 list-none p-0">
                {rows.slice(0, 3).map((row) => (
                  <li
                    key={row.log.id}
                    className="grid gap-2 border-0 border-t border-solid border-(--ds-border) py-4"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="grid min-w-0 gap-2">
                        <span className="flex items-center gap-1 text-[13px] font-semibold">
                          <LeaderAvatar />
                          {row.log.actor.name}
                        </span>
                        <p className="flex flex-wrap items-baseline gap-2 text-[13px] font-semibold">
                          {row.task.title}
                          <span className="text-[11px] font-normal text-(--ds-secondary)">
                            {row.task.course}
                          </span>
                        </p>
                      </div>
                      <button
                        type="button"
                        className={`${ui.link} shrink-0 text-[11px]`}
                        onClick={() => select(row)}
                      >
                        검토·확인 →
                      </button>
                    </div>
                    <div className="grid gap-3 rounded-md bg-(--ds-brandTint) p-2.5 text-[11px] leading-[17px]">
                      <p className="whitespace-pre-wrap wrap-anywhere">
                        {row.log.memo || "제출 메모 없음"}
                      </p>
                      <time
                        className="text-(--ds-muted)"
                        dateTime={row.log.createdAt}
                      >
                        {formatTaskTimestamp(row.log.createdAt)} · 완료 제출
                      </time>
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <FeedbackState
                state="empty"
                title="검토할 제출 메모가 없습니다."
              />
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
    <div className="leader-review-page grid gap-6 px-[100px] py-9 max-[1400px]:px-10 max-[800px]:px-4">
      <header className="flex min-h-[116px] flex-col justify-center gap-1.5 rounded-2xl bg-(--ds-brandTint) p-6">
        <h1 className="m-0 text-[28px] font-extrabold leading-[42px]">
          담당자 업무 관리
        </h1>
        <p className="text-[13px] text-(--ds-secondary)">
          담당자의 완료 내역과 제출 메모를 확인합니다.
        </p>
      </header>
      <p className="flex items-center gap-2.5 px-3.5 text-[13px]">
        <img src={infoIcon} alt="" />
        <span>
          {scope || "현재 조직·영역"} 범위의 업무를 확인할 수 있습니다. 다른
          조직의 데이터와 메모는 조회되지 않습니다.
        </span>
      </p>
      <div
        className={`grid items-start gap-6 ${selected ? "min-[1150px]:grid-cols-[minmax(0,998fr)_minmax(0,600fr)]" : ""}`}
      >
        <section
          className={`${ui.card} min-h-[650px] !pt-0`}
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
                className={`min-h-10 border-0 border-b-2 border-solid bg-transparent px-2 text-[13px] ${tab === value ? "border-(--ds-brand) font-bold text-(--ds-text)" : "border-transparent text-(--ds-muted)"}`}
                onClick={() => {
                  setTab(value);
                  setPage(1);
                  select(undefined);
                  setQuery("");
                  setCourse("");
                }}
              >
                {label}
                {tab === value && result.data
                  ? ` ${result.data.totalElements}`
                  : ""}
              </button>
            ))}
            <details className="ml-auto self-center text-xs text-(--ds-secondary)">
              <summary className="cursor-pointer">처리 기록</summary>
              <button
                className={ui.link}
                onClick={() => {
                  setTab("ALL");
                  setPage(1);
                  select(undefined);
                }}
              >
                전체 처리 기록
              </button>
            </details>
          </div>
          <div className="mb-5 flex flex-wrap gap-3">
            <label
              className={`${ui.control} [[data-theme=dark]_&]:bg-(--ds-subtle) flex min-w-0 items-center gap-2 ${selected ? "flex-1" : "w-[252px]"}`}
            >
              <LeaderIcon name="search" />
              <input
                className="w-full min-w-0 border-0 bg-transparent p-0 text-xs text-(--ds-text) outline-none"
                aria-label="업무 검색"
                placeholder="업무 또는 과정명 검색"
                title="현재 페이지 내 검색"
                maxLength={200}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </label>
            <select
              className={ui.control}
              aria-label="과정 필터"
              title="현재 페이지 내 과정 필터"
              value={course}
              onChange={(e) => setCourse(e.target.value)}
            >
              <option value="">전체 과정</option>
              {[
                ...new Set(result.data?.items.map((row) => row.task.course)),
              ].map((value) => (
                <option key={value}>{value}</option>
              ))}
            </select>
            <button
              className={ui.button}
              onClick={() => setDescending((value) => !value)}
            >
              제출일 {descending ? "최신순 ↓" : "오래된순 ↑"}
            </button>
            {(query || course) && (
              <button
                className={ui.link}
                onClick={() => {
                  setQuery("");
                  setCourse("");
                }}
              >
                초기화
              </button>
            )}
          </div>
          {notice && (
            <Alert
              type="success"
              className="mb-4"
              title={notice}
              closable
              onClose={() => setNotice("")}
            />
          )}
          <LeaderLoadState {...result} />
          {result.data &&
            (rows.length ? (
              <div className="overflow-x-auto rounded-t-lg border border-solid border-(--ds-border)">
                <table className={ui.table}>
                  <colgroup>
                    <col className="w-[35%]" />
                    <col className="w-[15%]" />
                    <col className="w-[16%]" />
                    <col className="w-[17%]" />
                    <col className="w-[13%]" />
                    <col className="w-[4%]" />
                  </colgroup>
                  <thead>
                    <tr>
                      <th>업무 / 과정</th>
                      <th>담당자</th>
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
                        className={`h-[72px] ${selected?.log.id === row.log.id ? "bg-(--ds-subtle)" : ""}`}
                      >
                        <td>
                          <button
                            type="button"
                            className="flex w-full items-center gap-4 border-0 bg-transparent p-0 text-left text-(--ds-text)"
                            onClick={() => select(row)}
                          >
                            <img src={editIcon} alt="" />
                            <span className="grid gap-1">
                              <strong className="text-[13px]">
                                {row.task.title}
                              </strong>
                              <span className="text-[11px] text-(--ds-muted)">
                                {row.task.course}
                              </span>
                            </span>
                          </button>
                        </td>
                        <td>
                          <span className="flex items-center gap-1">
                            <LeaderAvatar />
                            {row.log.actor.name}
                          </span>
                        </td>
                        <td className="text-(--ds-muted)">
                          {labels.area(row.task.area)}
                        </td>
                        <td className="text-(--ds-muted)">
                          <time dateTime={row.log.createdAt}>
                            {formatTaskTimestamp(row.log.createdAt)}
                          </time>
                        </td>
                        <td>
                          <LeaderBadge>{logLabel(row)}</LeaderBadge>
                        </td>
                        <td className="px-1!">
                          <button
                            className={ui.back}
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
              <FeedbackState
                state="empty"
                title="조건에 맞는 제출 내역이 없습니다."
              />
            ))}
          {result.data && (
            <Pagination
              className={`${ui.pagination} flex min-h-[52px] items-center justify-center`}
              current={page}
              pageSize={6}
              total={result.data.totalElements}
              showSizeChanger={false}
              onChange={(value) => {
                setPage(value);
                select(undefined);
              }}
            />
          )}
        </section>
        {selected && (
          <section
            className={`${ui.card} min-h-[650px]`}
            aria-label="제출 메모 검토"
          >
            {panel}
          </section>
        )}
      </div>
    </div>
  );
}

export function ReviewPanel({
  standalone = false,
  source,
  record,
  onClose,
  onChanged,
}: {
  source: LeaderDataSource;
  record: ReviewRow;
  standalone?: boolean;
  onClose: () => void;
  onChanged: () => void;
}) {
  const labels = useLabels();
  const detail = useLeaderLoad(
    (signal) => source.detail(record.task.id, signal),
    [source, record.task.id],
  );
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  const key = useRef(crypto.randomUUID());
  const task = detail.data?.task;
  const latest = task?.logs
    ?.filter((log) => log.action === "COMPLETE")
    .sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt))[0];
  const canReview =
    record.log.action === "COMPLETE" &&
    latest?.id === record.log.id &&
    task?.status === "승인 대기" &&
    task.needsReview !== false &&
    task.permissions?.canReview !== false;
  async function confirm() {
    if (!detail.data || !canReview || lock.current) return;
    lock.current = true;
    setSaving(true);
    setError("");
    try {
      await source.review(record.task.id, detail.data.version, key.current);
      onChanged();
    } catch (error) {
      setError(error instanceof Error ? error.message : "저장하지 못했습니다.");
      if (error instanceof ApiError && error.status === 409) {
        detail.retry();
        key.current = crypto.randomUUID();
      }
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }
  return (
    <div className="grid gap-6">
      <button
        className={ui.back}
        disabled={saving}
        aria-label="검토 닫기"
        onClick={onClose}
      >
        <LeaderIcon name="back" />
      </button>
      <div className="flex items-center justify-between gap-3">
        <h2 className="m-0 text-lg font-bold">제출 메모 검토</h2>
        <span className="text-xs text-(--ds-secondary)">{record.task.id}</span>
      </div>
      <LeaderLoadState {...detail} />
      {error && <Alert type="error" title={error} />}
      {task && (
        <div className="grid gap-3">
          <LeaderBadge>
            {task.reviewedAt
              ? "확인 완료"
              : task.status === "승인 대기"
                ? "확인 대기"
                : "확인 취소"}
          </LeaderBadge>
          <h3 className="m-0 text-xl font-extrabold leading-8">{task.title}</h3>
          <p className="text-xs text-(--ds-secondary)">
            {task.course} · {labels.area(task.area)}
          </p>
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="flex items-center gap-2 font-bold">
              <LeaderAvatar />
              {record.log.actor.name}
            </span>
            <time className="text-(--ds-muted)" dateTime={record.log.createdAt}>
              {formatTaskTimestamp(record.log.createdAt)}
            </time>
          </div>
          <div className={`grid gap-2.5 rounded-lg border border-solid border-(--ds-border) ${standalone ? "bg-(--ds-overlay)" : "bg-(--ds-subtle)"} p-5`}>
            <strong className="text-xs">
              {record.log.action === "CANCEL"
                ? "완료 취소 사유"
                : "완료 제출 메모"}
            </strong>
            <p className="whitespace-pre-wrap text-sm leading-[21px] wrap-anywhere">
              {record.log.memo || "제출 메모 없음"}
            </p>
          </div>
          <p className="text-xs text-(--ds-secondary)">
            확인하면 담당자의 완료 내역이 확정됩니다.
            <br />
            완료 취소 시 확인이 해제되며 이력은 보존됩니다.
          </p>
          {canReview ? (
            <button
              className={`${ui.primary} mt-2 w-[121px] justify-self-end`}
              disabled={saving}
              onClick={confirm}
            >
              {saving ? "저장 중…" : "확인 완료"}
            </button>
          ) : (
            <p className="text-xs text-(--ds-muted)" role="status">
              현재 상태 또는 권한으로 확인할 수 없습니다.
            </p>
          )}
          <details className="mt-2 text-xs text-(--ds-secondary)">
            <summary className="cursor-pointer">처리 이력</summary>
            <ol className="grid gap-3 pl-5">
              {task.logs?.map((log) => (
                <li key={log.id}>
                  {log.action === "REVIEW"
                    ? "리더 확인"
                    : log.action === "CANCEL"
                      ? "완료 취소"
                      : "완료 제출"}{" "}
                  · {log.actor.name} · {formatTaskTimestamp(log.createdAt)}
                  <p className="whitespace-pre-wrap wrap-anywhere">
                    {log.memo}
                  </p>
                </li>
              ))}
            </ol>
          </details>
        </div>
      )}
    </div>
  );
}
