import { useEffect, useRef, useState } from 'react';
import { Button, Modal, Pagination, Select } from 'antd';
import dayjs from 'dayjs';
import { CalendarRangePicker, FeedbackState, useMediaQuery } from '../../../shared/design-system/index.ts';
import userIcon from './assets/user.svg';
import { ReportLayout } from './ReportLayout.tsx';
import { userApi } from '../../users/userApi.ts';
import { useAsyncLoad } from '../../../shared/hooks/useAsyncLoad.tsx';
import backIcon from '../../courses/course-confirm-back.svg';
import { auditLogToRow, auditPageSize, listAuditLogs } from './auditApi.ts';
import type { AuditRow } from './auditLogs.ts';
import { auditLabels, auditActions, isGlobalAuditAction, emptyAuditFilter } from './auditLogs.ts';
export function AuditLogs({
  businessId,
  businessName,
  onNavigate,
}: {
  businessId: string;
  businessName: string;
  onNavigate: (menu: string) => void;
}) {
  const [draft, setDraft] = useState(emptyAuditFilter),
    [filter, setFilter] = useState(emptyAuditFilter);
  const [page, setPage] = useState(1),
    [selected, setSelected] = useState<string>();
  const [revision, refresh] = useState(0);
  const [remote, setRemote] = useState<{ rows: AuditRow[]; total: number }>();
  const [loadError, setLoadError] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    setRemote(undefined);
    setLoadError(false);
    void listAuditLogs(
      {
        businessId: isGlobalAuditAction(filter.action) ? undefined : businessId,
        action: filter.action,
        from: filter.from,
        to: filter.to,
        page,
      },
      controller.signal,
    )
      .then((result) => {
        if (!controller.signal.aborted)
          setRemote({ rows: result.items.map(auditLogToRow), total: result.totalElements });
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true);
      });
    return () => controller.abort();
  }, [businessId, filter, page, revision]);

  const visibleRows = remote?.rows ?? [];
  const total = remote?.total ?? 0;
  const currentPage = page;
  const viewState = loadError ? 'error' : remote ? 'ready' : 'loading';
  const detail = visibleRows.find((row) => row.id === selected);
  // 옆 패널을 둘 폭(1536px 이상)이 없으면 목록 아래로 밀리지 않게 이벤트 상세를 팝업으로 연다.
  const sidePanel = useMediaQuery('(min-width: 1536px)');
  const opener = useRef<HTMLButtonElement>(null);
  function changePage(next: number) {
    setSelected(undefined);
    setPage(next);
  }
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;

  return (
    <ReportLayout
      active="audit"
      onNavigate={onNavigate}
      title="감사 로그"
      description="사용자 권한, 과정, 가져오기 및 운영 설정의 변경 이력을 조회합니다."
    >
      <div className="flex flex-wrap items-center gap-4 [&_.ant-btn]:h-[42px]! [&_.ant-input]:h-[42px]! [&_.ant-picker]:min-h-[42px] [&_.ant-select]:h-[42px] [&_.ant-select]:font-semibold [&_.ant-select]:bg-(--ds-workspaceSurface)!">
        <CalendarRangePicker
          aria-label="감사 기간"
          className="w-[222px] max-w-full bg-(--ds-workspaceSurface)! [&_.ant-picker-suffix]:-order-1 [&_.ant-picker-suffix]:me-2 [&_.ant-picker-suffix]:ms-0 [&_input]:text-[13px]!"
          format="YYYY.MM.DD."
          separator="~"
          placeholder={['시작일', '종료일']}
          value={[draft.from ? dayjs(draft.from) : null, draft.to ? dayjs(draft.to) : null]}
          allowEmpty={[true, true]}
          onChange={(dates) =>
            setDraft((previous) => ({
              ...previous,
              from: dates?.[0]?.format('YYYY-MM-DD') ?? '',
              to: dates?.[1]?.format('YYYY-MM-DD') ?? '',
            }))
          }
        />
        <Select
          aria-label="이벤트"
          className="min-w-28"
          value={draft.action}
          onChange={(action) => setDraft({ ...draft, action })}
          options={[
            { value: '', label: '이벤트 전체' },
            ...auditActions.map((value) => ({ value, label: auditLabels[value] })),
          ]}
        />
        <Button
          type="primary"
          disabled={invalid}
          onClick={() => {
            setFilter(draft);
            changePage(1);
            refresh((v) => v + 1);
          }}
        >
          조회하기
        </Button>
        {Object.values(draft).some(Boolean) && (
          <Button
            onClick={() => {
              setFilter(emptyAuditFilter);
              setDraft(emptyAuditFilter);
              changePage(1);
            }}
          >
            초기화
          </Button>
        )}
      </div>
      {invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
      <div
        className={
          detail && sidePanel
            ? 'grid min-w-0 items-start gap-5 2xl:grid-cols-[minmax(0,1fr)_min(34%,460px)]'
            : 'grid min-w-0 gap-5'
        }
      >
        {viewState === 'loading' || viewState === 'error' ? (
          <FeedbackState state={viewState} onRetry={() => refresh((v) => v + 1)} />
        ) : (
          <section
            aria-labelledby="audit-list-title"
            className={`${card} gap-5 pt-[22px] pb-6 ${detail ? 'px-5' : 'px-4 lg:px-[31px]'}`}
          >
            <header className="flex items-center justify-between gap-3">
              <h2 id="audit-list-title" className={heading}>
                감사 이벤트 목록
              </h2>
              <span className="shrink-0 text-xs text-(--ds-secondary)">전체 {total}건</span>
            </header>
            <div
              className="overflow-x-auto rounded-lg border border-solid border-(--ds-border)"
              tabIndex={0}
              role="region"
              aria-label="감사 이벤트 표"
            >
              <table className="w-full min-w-[550px] table-fixed border-collapse text-left text-[13px] leading-[1.5]">
                <colgroup>
                  {(detail ? [17, 15, 11, 42, 15] : [18, 16, 12, 39, 15]).map((width, index) => (
                    <col key={index} style={{ width: width + '%' }} />
                  ))}
                </colgroup>
                <thead className="bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary)">
                  <tr>
                    {['시각', '이벤트', '담당자', '대상 / 적용 범위', '결과'].map((label) => (
                      <th key={label} scope="col" className="h-[33px] px-2 font-bold xl:px-6">
                        {label}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {visibleRows.length === 0 && (
                    <tr>
                      <td colSpan={5}>
                        <FeedbackState
                          state="empty"
                          title={
                            Object.values(filter).some(Boolean) ? '검색 결과가 없습니다.' : '전체 감사 기록이 없습니다.'
                          }
                        />
                      </td>
                    </tr>
                  )}
                  {visibleRows.map((row) => (
                    <tr
                      key={row.id}
                      className={`h-[57px] border-t border-(--ds-border) [&>td]:px-2 xl:[&>td]:px-6 ${row.id === detail?.id ? 'bg-(--ds-rowSelected)' : ''}`}
                    >
                      <td className="font-bold">
                        <time dateTime={row.createdAt} title={auditTime.format(new Date(row.createdAt))}>
                          {listTime
                            .format(new Date(row.createdAt))
                            .replace(/\.\s*/g, '.')
                            .replace(/\.(?=\d{2}:)/, ' ')}
                        </time>
                      </td>
                      <td>
                        <AuditBadge action={row.action} />
                      </td>
                      <td className="pr-1!">
                        <span className="flex min-w-0 items-center gap-1.5">
                          {row.actorId && (
                            <span className="grid size-5 shrink-0 place-items-center rounded-full bg-(--ds-border)">
                              <img src={userIcon} alt="" />
                            </span>
                          )}
                          <span className="truncate" title={row.actorId ?? undefined}>
                            {row.actorId ?? '시스템'}
                          </span>
                        </span>
                      </td>
                      <td className="wrap-anywhere">
                        <span className="block">{auditTarget(row)}</span>
                        <span className="mt-1 block">{auditScope(row)}</span>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="min-h-6 rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-2 font-bold whitespace-nowrap hover:bg-(--ds-subtle)"
                          aria-expanded={row.id === detail?.id}
                          onClick={(event) => {
                            opener.current = event.currentTarget;
                            setSelected(row.id);
                          }}
                        >
                          기록 보기
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {total > auditPageSize && (
              <Pagination
                aria-label="감사 이벤트 페이지"
                className="m-0! justify-center gap-0! [&>li]:h-[23px]! [&>li]:leading-[23px]! [&>li]:min-w-5! [&_.ant-pagination-item]:bg-transparent! [&_.ant-pagination-item_a]:text-(--ds-muted)! [&_.ant-pagination-item]:min-w-5! [&_.ant-pagination-item-active]:border-transparent! [&_.ant-pagination-item-active_a]:font-bold! [&_.ant-pagination-item-active_a]:text-(--ds-text)!"
                size="small"
                current={currentPage}
                pageSize={auditPageSize}
                total={total}
                showSizeChanger={false}
                onChange={changePage}
              />
            )}
          </section>
        )}
        {detail && sidePanel && (
          <AuditDetail
            key={detail.id}
            row={detail}
            businessName={businessName}
            onClose={() => {
              setSelected(undefined);
              opener.current?.focus();
            }}
          />
        )}
      </div>
      <Modal
        open={Boolean(detail) && !sidePanel}
        destroyOnHidden
        width={480}
        centered
        footer={null}
        closable={false}
        title={<span className="sr-only">이벤트 상세</span>}
        classNames={{ container: 'p-0! rounded-xl! overflow-hidden', header: 'hidden!' }}
        onCancel={() => {
          setSelected(undefined);
          opener.current?.focus();
        }}
      >
        {detail && !sidePanel && (
          <AuditDetail
            key={detail.id}
            row={detail}
            businessName={businessName}
            onClose={() => {
              setSelected(undefined);
              opener.current?.focus();
            }}
          />
        )}
      </Modal>
    </ReportLayout>
  );
}

const card =
  'grid min-w-0 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) text-(--ds-text)';
const heading = 'm-0 font-(family-name:--ds-font-heading) text-lg leading-[27px] font-extrabold';
const listTime = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});
const auditTime = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
});
const auditTarget = (row: AuditRow) => `${row.targetType} · ${row.targetId}`;
const auditScope = (row: AuditRow) => [row.org, row.area].filter(Boolean).join(' / ');

function AuditBadge({ action }: { action: string }) {
  const colors = {
    SCHEDULE: 'ds-status-progress',
    DELETE: 'bg-(--ds-dangerBg) text-(--ds-danger)',
    CANCEL: 'bg-(--ds-deadlineBg) text-(--ds-deadlineText)',
    UNREVIEW: 'bg-(--ds-neutralBg) text-(--ds-neutral)',
  } as Record<string, string>;
  return (
    <span
      className={`ds-status inline-block max-w-full wrap-anywhere whitespace-normal! rounded px-2 py-[3px] text-xs font-bold ${colors[action] ?? 'bg-(--ds-infoBg) text-(--ds-info)'}`}
    >
      {auditLabels[action] ?? action}
    </span>
  );
}

function AuditDetail({ row, businessName, onClose }: { row: AuditRow; businessName: string; onClose: () => void }) {
  const back = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    back.current?.focus();
  }, [row.id]);
  const actorId = row.source === '감사 로그 API' ? row.actorId : null;
  const actor = useAsyncLoad(
    async (signal) => (actorId ? (await userApi.user(actorId, signal)).name : null),
    [actorId],
  );
  const actorLabel = actorId
    ? actor.data || (actor.loading ? '이름 조회 중' : `이름 확인 불가 (사용자 ${actorId})`)
    : (row.actorId ?? '시스템');
  const fields = [
    ['실행자', actorLabel],
    ['발생 시각', auditTime.format(new Date(row.createdAt)) + ' KST'],
    ['적용 범위', auditScope(row)],
    ['사업', row.businessId ? businessName || row.businessId : '—'],
  ];
  return (
    <aside
      id="audit-detail"
      aria-labelledby="audit-detail-title"
      className={`${card} gap-3 p-6 leading-[1.5] wrap-anywhere`}
      onKeyDown={(event) => {
        if (event.key === 'Escape') onClose();
      }}
    >
      <button
        ref={back}
        type="button"
        aria-label="이벤트 상세 닫기"
        onClick={onClose}
        className="w-fit rounded border-0 bg-transparent p-0 hover:bg-(--ds-subtle) focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-(--ds-focus)"
      >
        <img src={backIcon} alt="" className="block [[data-theme=dark]_&]:invert" />
      </button>
      <h2 id="audit-detail-title" className={heading}>
        이벤트 상세
      </h2>
      <div>
        <AuditBadge action={row.action} />
      </div>
      <p className="m-0 text-lg font-bold">{auditTarget(row)}</p>
      {row.course && <p className="m-0 text-[13px] text-(--ds-secondary)">{row.course}</p>}
      <dl className="m-0 grid gap-3">
        {fields.map(([label, value]) => (
          <div key={label} className="grid gap-2">
            <dt className="text-[13px] font-bold">{label}</dt>
            <dd className="m-0 min-h-[42px] rounded-md border border-solid border-(--ds-border) px-3 py-[11px] text-sm">
              {value}
            </dd>
          </div>
        ))}
      </dl>
      <section className="grid gap-2.5 rounded-lg bg-(--ds-brandTintOnSurface) p-3 text-[13px]">
        <h3 className="m-0 text-[13px] font-bold">변경 전 → 변경 후</h3>
        {row.changes.length ? (
          row.changes.map((change, index) => (
            <div key={index} className="grid gap-1">
              <p className="m-0 text-(--ds-secondary)">{change.field}</p>
              <p className="m-0">
                {change.valuesUnrecorded ? '변경 전후 값 미기록' : `${change.before} → ${change.after}`}
              </p>
            </div>
          ))
        ) : (
          <p className="m-0">변경 전후 값 미기록</p>
        )}
        {row.reason !== '사유 필드 없음' && (
          <div className="grid gap-1">
            <p className="m-0 text-(--ds-secondary)">변경 사유</p>
            <p className="m-0">{row.reason}</p>
          </div>
        )}
      </section>
      <footer className="grid gap-1 text-xs text-(--ds-secondary)">
        <span>기록 식별 · {row.id}</span>
        {row.source !== '감사 로그 API' && <span>출처 · {row.source}</span>}
        {row.related && <span>연관 기록 · {row.related}</span>}
      </footer>
    </aside>
  );
}
