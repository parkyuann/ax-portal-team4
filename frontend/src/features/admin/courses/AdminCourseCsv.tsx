import { useRef, useState } from 'react';
import { Alert, Button, Checkbox, Table, Tabs } from 'antd';
import { ConfirmDialog, StatusTag } from '../../../shared/design-system/index.ts';
import { applyCourseCsv, cancelCourseCsv, previewCourseCsv } from './courseImportApi.ts';
import type { ImportRow, ImportStatus } from './courseImportApi.ts';
import { CourseCsvLayout, csvTableClass, csvTabsClass } from './CourseCsvLayout.tsx';
import { ApiError } from '../../../shared/api/http.ts';
import { lookupApi } from '../../../shared/api/lookupApi.ts';

type Review = Awaited<ReturnType<typeof previewCourseCsv>>;
const labels: Record<ImportStatus, string> = {
  ADD: '추가',
  CHANGE: '변경',
  UNCHANGED: '그대로',
  ERROR: '오류',
  MISSING: '파일에 없음',
};
const changes: Record<string, string> = {
  externalKey: '외부 키',
  businessId: '사업',
  name: '과정명',
  startDate: '시작일',
  endDate: '종료일',
  capacity: '정원',
  lengthType: '과정 유형',
  orgUnitId: '소속 조직',
  assignees: '담당자 배정',
};

function displayChange(value: unknown) {
  if (value == null || value === '') return '—';
  if (Array.isArray(value)) return value.length ? value.length + '개 영역 배정' : '미배정';
  const text = String(value);
  return text === 'LONG' ? '장기' : text === 'SHORT' ? '단기' : text;
}

function errorTitle(error: unknown, fallback: string, validationMessage = fallback) {
  if (!(error instanceof ApiError)) return fallback;
  if (error.status >= 500) return `${fallback} 서버 오류 (HTTP ${error.status}).`;
  if (error.code === 'PREVIEW_STALE') return '검증 후 데이터가 변경되었습니다. Dry Run을 다시 실행해 주세요.';
  if (error.code === 'INVALID_IMPORT_STATE') return '검증 결과를 적용할 수 없습니다. Dry Run을 다시 실행해 주세요.';
  return error.status === 422 ? validationMessage : error.message;
}

export function AdminCourseCsv({ businessId, onBack }: { businessId: string; onBack: () => void }) {
  const lock = useRef(false);
  const [file, setFile] = useState<File>();
  const [review, setReview] = useState<Review>();
  const [tab, setTab] = useState('all');
  const [approved, approve] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [requestId, setRequestId] = useState<string>();
  const job = review?.job;
  const ready = job?.status === 'PREVIEW';
  const changed = job ? job.counts.added + job.counts.changed : 0;
  const canApply = ready && changed > 0 && job.counts.error === 0 && !busy;

  async function run(action: () => Promise<void>) {
    if (lock.current) return;
    lock.current = true;
    setError('');
    setRequestId(undefined);
    setBusy(true);
    try {
      await action();
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  function reportError(error: unknown, fallback: string, validationMessage?: string) {
    setError(errorTitle(error, fallback, validationMessage));
    setRequestId(error instanceof ApiError ? error.requestId : undefined);
  }

  function resetReview() {
    setReview(undefined);
    setTab('all');
    approve(false);
  }

  async function replaceFile(next: File) {
    if (lock.current) return '현재 검증이 진행 중입니다.';
    let message: string | undefined;
    const describe = (error: unknown, fallback: string, validationMessage?: string) => {
      const detail = errorTitle(error, fallback, validationMessage);
      return error instanceof ApiError && error.requestId ? `${detail} (요청 ID ${error.requestId})` : detail;
    };
    await run(async () => {
      if (ready) {
        try {
          await cancelCourseCsv(job);
        } catch (error) {
          message = describe(error, '이전 검증을 취소하지 못했습니다.');
          return;
        }
      }
      resetReview();
      setFile(undefined);
      try {
        const result = await previewCourseCsv(next);
        setFile(next);
        setReview(result);
      } catch (error) {
        message = describe(error, 'CSV 사전 검증에 실패했습니다.', 'CSV 형식과 필수 열을 확인해 주세요.');
      }
    });
    return message;
  }

  async function dryRun() {
    if (!file) return;
    await run(async () => {
      try {
        if (ready) await cancelCourseCsv(job);
        resetReview();
        setReview(await previewCourseCsv(file));
      } catch (error) {
        reportError(error, 'CSV 사전 검증에 실패했습니다.', 'CSV 형식과 필수 열을 확인해 주세요.');
      }
    });
  }

  async function cancel(goBack: boolean) {
    await run(async () => {
      try {
        if (ready) {
          const cancelled = await cancelCourseCsv(job);
          if (review) setReview({ ...review, job: cancelled });
        }
        if (goBack) onBack();
      } catch (error) {
        reportError(error, '검증을 취소하지 못했습니다.');
      }
    });
  }

  async function apply() {
    if (!canApply || !review || !approved) return;
    await run(async () => {
      try {
        setReview({ ...review, job: await applyCourseCsv(review.job) });
      } catch (error) {
        reportError(error, '변경 내용을 적용하지 못했습니다.');
      } finally {
        setConfirm(false);
      }
    });
  }

  async function downloadTemplate() {
    await run(async () => {
      try {
        const { items } = await lookupApi.list('areas', businessId);
        const headers = [
          'external_key',
          'business',
          'name',
          'start_date',
          'end_date',
          'capacity',
          'length_type',
          'org_unit',
          ...items.filter((item) => item.active).map((item) => 'assignee_' + item.code),
        ];
        const url = URL.createObjectURL(
          new Blob(['\uFEFF' + headers.join(',') + '\r\n'], { type: 'text/csv;charset=utf-8' }),
        );
        const link = document.createElement('a');
        link.href = url;
        link.download = 'courses_template.csv';
        link.click();
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      } catch (error) {
        reportError(error, 'CSV 양식을 만들지 못했습니다.');
      }
    });
  }

  const rows =
    tab === 'MISSING'
      ? (review?.missing ?? [])
      : (review?.rows ?? []).filter((row) => tab === 'all' || row.status === tab);
  const counts = job
    ? {
        ADD: job.counts.added,
        CHANGE: job.counts.changed,
        UNCHANGED: job.counts.unchanged,
        ERROR: job.counts.error,
        MISSING: job.missingCoursesCount,
      }
    : undefined;

  return (
    <>
      <CourseCsvLayout
        file={file}
        busy={busy}
        rowCount={review?.rows.length}
        uploadedAt={
          job &&
          new Date(job.createdAt).toLocaleString('ko-KR', { dateStyle: 'short', timeStyle: 'short', hour12: false })
        }
        onFile={replaceFile}
        onBack={() => void cancel(true)}
        action={
          ready && (
            <Button
              type="primary"
              disabled={!canApply}
              onClick={() => setConfirm(true)}
              className="h-[38px]! rounded-md! text-[13px]! font-bold!"
            >
              과정 적용하기
            </Button>
          )
        }
        feedback={
          error ? (
            <Alert
              type="error"
              showIcon
              title={error}
              description={requestId && `요청 ID ${requestId}`}
              action={
                !review &&
                file && (
                  <Button disabled={busy} onClick={() => void dryRun()}>
                    다시 검증
                  </Button>
                )
              }
            />
          ) : job?.status === 'APPLIED' ? (
            <Alert type="success" showIcon title={'과정 적용 완료 · ' + changed + '건'} />
          ) : job?.status === 'CANCELLED' ? (
            <Alert type="success" showIcon title="검증을 취소했습니다." />
          ) : ready && job.counts.error > 0 ? (
            <Alert type="warning" showIcon title="오류가 있는 행을 모두 수정한 후 파일을 다시 검증해 주세요." />
          ) : undefined
        }
      >
        {counts && (
          <>
            <Tabs
              className={csvTabsClass}
              activeKey={tab}
              onChange={setTab}
              items={[
                { key: 'all', label: '전체 ' + review?.rows.length },
                ...(['ADD', 'CHANGE', 'ERROR', 'UNCHANGED', 'MISSING'] as const)
                  .filter((key) => (key !== 'UNCHANGED' && key !== 'MISSING') || counts[key] > 0)
                  .map((key) => ({ key, label: labels[key] + ' ' + counts[key] })),
              ]}
            />
            <Table<ImportRow>
              rowKey={(row) => row.status + '-' + row.rowNumber}
              size="middle"
              dataSource={rows}
              scroll={{ x: 680 }}
              pagination={rows.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
              className={csvTableClass}
              columns={[
                { title: '라인', width: '10%', render: (_, row) => (row.status === 'MISSING' ? '—' : row.rowNumber) },
                {
                  title: '판정',
                  width: '10%',
                  render: (_, row) => (
                    <StatusTag
                      tone={
                        row.status === 'ERROR'
                          ? 'danger'
                          : row.status === 'ADD'
                            ? 'success'
                            : row.status === 'CHANGE'
                              ? 'warning'
                              : 'info'
                      }
                      lightProgress={row.status === 'CHANGE'}
                    >
                      {labels[row.status]}
                    </StatusTag>
                  ),
                },
                {
                  title: '과정명 / 외부키',
                  width: '20%',
                  render: (_, row) => (
                    <>
                      {row.changes.find((change) => change.field === 'name')?.after != null && (
                        <div>{displayChange(row.changes.find((change) => change.field === 'name')?.after)}</div>
                      )}
                      {row.key ?? '—'}
                    </>
                  ),
                },
                {
                  title: '기간',
                  width: '20%',
                  render: (_, row) => {
                    const start = row.changes.find((change) => change.field === 'startDate');
                    const end = row.changes.find((change) => change.field === 'endDate');
                    return start || end ? displayChange(start?.after) + ' ~ ' + displayChange(end?.after) : '—';
                  },
                },
                {
                  title: '담당자',
                  width: '20%',
                  render: (_, row) => displayChange(row.changes.find((change) => change.field === 'assignees')?.after),
                },
                {
                  title: '검증 내용',
                  render: (_, row) => {
                    const issues = [...row.errors, ...row.warnings];
                    if (row.status === 'MISSING') return '기존 과정 유지';
                    return (
                      <div className="grid gap-1">
                        {issues.map((issue, index) => (
                          <div key={index}>{issue.message}</div>
                        ))}
                        {row.status === 'CHANGE' &&
                          row.changes.map((change) => (
                            <div key={change.field}>
                              {changes[change.field] ?? change.field} · {displayChange(change.before)} →{' '}
                              {displayChange(change.after)}
                            </div>
                          ))}
                        {row.status === 'ADD' && <span>필수값·외부키 확인 완료</span>}
                        {row.status === 'UNCHANGED' && <span>변경 사항 없음</span>}
                      </div>
                    );
                  },
                },
              ]}
            />
          </>
        )}
      </CourseCsvLayout>
      <div className="mt-4 flex flex-wrap justify-end gap-2 min-[1280px]:mx-6">
        {!!job?.counts.warning && (
          <span className="self-center text-xs text-(--ds-secondary)">경고 {job.counts.warning}건</span>
        )}
        <Button disabled={busy} onClick={() => void downloadTemplate()}>
          CSV 양식 다운로드
        </Button>
        {ready ? (
          <Button disabled={busy} onClick={() => void cancel(false)}>
            검증 취소
          </Button>
        ) : (
          file &&
          job && (
            <Button disabled={busy} onClick={() => void dryRun()}>
              다시 검증
            </Button>
          )
        )}
      </div>
      <ConfirmDialog
        open={confirm}
        title="검증한 과정을 적용할까요?"
        confirmLabel="적용 확인"
        confirmDisabled={!canApply || !approved}
        onCancel={() => {
          setConfirm(false);
          approve(false);
        }}
        onConfirm={apply}
      >
        <p>
          추가 {job?.counts.added ?? 0}건 · 변경 {job?.counts.changed ?? 0}건을 적용합니다.
        </p>
        <p>파일에 없는 기존 과정은 유지됩니다.</p>
        <div className="mt-3 grid gap-2">
          <Checkbox checked={approved} onChange={(event) => approve(event.target.checked)}>
            검증 결과와 변경 내용을 확인했습니다.
          </Checkbox>
        </div>
      </ConfirmDialog>
    </>
  );
}
