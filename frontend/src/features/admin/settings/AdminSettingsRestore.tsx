import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Modal, Pagination, Table, Tabs } from 'antd';
import { StatusTag } from '../../../shared/design-system/index.ts';
import { AdminSettingsPanel, settingsTableClass } from './AdminSettingsPanel.tsx';
import { importJobPath, type ImportJob, type ImportRow } from '../courses/courseImportApi.ts';
import archiveIcon from './assets/archive.svg';
import backIcon from './assets/back.svg';
import infoIcon from './assets/restore-info.svg';
import uploadIcon from './assets/upload.svg';
import { ApiError, request } from '../../../shared/api/http.ts';
import { type Page } from '../../../shared/api/page.ts';

type SettingsJob = ImportJob<string>;
type Kind = { value: string; label: string };
const labels = { ADD: '추가', CHANGE: '변경', UNCHANGED: '유지', ERROR: '오류', MISSING: '파일에 없음' };
const fieldLabels: Record<string, string> = { date: '날짜', name: '이름', source: '출처' };
const display = (value: unknown) => (value == null ? '—' : typeof value === 'string' ? value : JSON.stringify(value));
const pageSize = 6;

function ImportRowStatus({ status }: { status: ImportRow['status'] }) {
  return (
    <StatusTag
      tone={status === 'ADD' ? 'success' : status === 'ERROR' ? 'danger' : status === 'CHANGE' ? 'warning' : 'neutral'}
    >
      {labels[status]}
    </StatusTag>
  );
}

function ImportRowChanges({ row }: { row: ImportRow }) {
  return (
    <div className="grid min-w-0 gap-1 wrap-anywhere">
      {row.changes.map((change) => (
        <span key={change.field}>
          {fieldLabels[change.field] ?? change.field} · {display(change.before)} → {display(change.after)}
        </span>
      ))}
      {[...row.errors, ...row.warnings].map((issue, index) => (
        <span key={index}>{issue.message}</span>
      ))}
      {!row.changes.length && !row.errors.length && !row.warnings.length && '—'}
    </div>
  );
}

export function AdminSettingsRestore({ kinds }: { kinds: readonly Kind[] }) {
  const fileInput = useRef<HTMLInputElement>(null);
  const lock = useRef(false);
  const [job, setJob] = useState<SettingsJob>();
  const [fileSize, setFileSize] = useState(0);
  const [rows, setRows] = useState<Page<ImportRow>>();
  const [details, setDetails] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [page, setPage] = useState(1);
  const [tab, setTab] = useState('all');
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [rowError, setRowError] = useState(false);
  const count = job ? job.counts.added + job.counts.changed : 0;
  const canApply = job?.status === 'PREVIEW' && count > 0 && job.counts.error === 0;
  const jobId = job?.id;

  useEffect(() => {
    if (!details || confirm || !jobId) return;
    const controller = new AbortController();
    setRows(undefined);
    setRowError(false);
    const query = new URLSearchParams({ page: String(page), size: String(pageSize) });
    if (tab !== 'all') query.set('rowStatus', tab);
    request<{ job: SettingsJob; rows: Page<ImportRow> }>(importJobPath(jobId) + '?' + query, {
      signal: controller.signal,
    })
      .then((result) => {
        if (controller.signal.aborted) return;
        setRows(result.rows);
        setJob(result.job);
      })
      .catch(() => {
        if (!controller.signal.aborted) setRowError(true);
      });
    return () => controller.abort();
  }, [details, confirm, jobId, page, tab, reload]);

  async function run(action: () => Promise<void>) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError('');
    try {
      await action();
    } catch (cause) {
      if (cause instanceof ApiError && ['PREVIEW_STALE', 'INVALID_IMPORT_STATE'].includes(cause.code ?? '')) {
        setError('미리보기 결과를 적용할 수 없습니다. 파일을 다시 선택해 새로 검토해 주세요.');
        setConfirm(false);
      } else {
        setError(cause instanceof Error ? cause.message : '설정 가져오기를 처리하지 못했습니다.');
      }
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  function preview(file: File) {
    return run(async () => {
      if (!/\.json$/i.test(file.name) || !file.size || file.size > 10 * 1024 * 1024) {
        throw new Error('비어 있지 않은 10MB 이하의 JSON 파일을 선택해 주세요.');
      }
      let bundle: { kind?: unknown } | null;
      try {
        bundle = JSON.parse(await file.text());
      } catch {
        throw new Error('JSON 파일 형식을 확인해 주세요.');
      }
      const kind = kinds.find((item) => item.value === bundle?.kind);
      if (!kind) throw new Error('내보내기에서 지원하는 설정 항목의 JSON 파일을 선택해 주세요.');

      if (job?.status === 'PREVIEW') {
        try {
          await request(importJobPath(job.id) + '/cancel', { method: 'POST', body: {} });
        } catch (cause) {
          if (!(cause instanceof ApiError) || ![404, 409].includes(cause.status)) throw cause;
        }
      }
      setJob(undefined);
      setPage(1);
      setTab('all');
      const body = new FormData();
      body.set('file', file);
      setJob(await request<SettingsJob>('/admin/import?dryRun=true&kind=' + kind.value, { method: 'POST', body }));
      setFileSize(file.size);
    });
  }

  function apply() {
    if (!job || !canApply) return;
    return run(async () => {
      setJob(
        await request<SettingsJob>(importJobPath(job.id) + '/apply', {
          method: 'POST',
          idempotencyKey: job.id,
          body: { previewRevision: job.previewRevision, skipErrorRows: false },
        }),
      );
      setConfirm(false);
      setDetails(false);
    });
  }

  const total = job ? count + job.counts.unchanged + job.counts.error : 0;
  const category = kinds.find((kind) => kind.value === job?.kind.toLowerCase())?.label;
  const sizeLabel = fileSize >= 1024 ? `${Math.round(fileSize / 1024).toLocaleString('ko-KR')} KB` : `${fileSize} B`;
  const summary = [
    { label: '추가', count: job?.counts.added, color: 'bg-(--ds-successBg) text-(--ds-success)' },
    { label: '변경', count: job?.counts.changed, color: 'bg-(--ds-dangerBg) text-(--ds-danger)' },
    { label: '유지', count: job?.counts.unchanged, color: 'bg-(--ds-subtle) text-(--ds-secondary)' },
    ...(job?.counts.error
      ? [{ label: '오류', count: job.counts.error, color: 'bg-(--ds-dangerBg) text-(--ds-danger)' }]
      : []),
  ];
  return (
    <AdminSettingsPanel title="설정 가져오기" extra={<span className="text-xs text-(--ds-secondary)">JSON</span>}>
      <div className="flex min-h-[148px] flex-col items-center justify-center gap-2 rounded-lg border border-dashed border-(--ds-border) bg-(--ds-page) px-6 py-4 text-center">
        <img src={uploadIcon} alt="" />
        <strong className="max-w-full break-all text-[13px]">{job?.fileName ?? '설정 파일 복원'}</strong>
        <p className="m-0 text-xs text-(--ds-secondary)">
          {job
            ? `JSON · ${sizeLabel} · ${job.status === 'APPLIED' ? '적용 완료' : '파일 선택 완료 / 실제 반영 전'}`
            : 'JSON · 10MB 이하'}
        </p>
        <input
          hidden
          ref={fileInput}
          type="file"
          aria-label="설정 JSON 파일"
          accept=".json,application/json"
          onChange={(event) => {
            const file = event.currentTarget.files?.[0];
            event.currentTarget.value = '';
            if (file) void preview(file);
          }}
        />
        <Button
          className="h-[38px]! rounded-md! px-3.5! text-[13px] font-bold"
          loading={busy && !confirm}
          onClick={() => fileInput.current?.click()}
        >
          {job ? '파일 다시 선택' : '파일 선택'}
        </Button>
      </div>
      {error && !details && !confirm && <Alert type="error" showIcon title={error} />}
      {job?.status === 'APPLIED' && <Alert type="success" showIcon title="설정을 적용했습니다." />}
      {job?.status !== 'APPLIED' && (
        <div
          className="flex flex-wrap items-center justify-between gap-4 border-0 border-t border-solid border-(--ds-border) pt-4"
          aria-label="반영 예정 요약"
        >
          <div className="grid min-w-0 gap-2">
            <h3 className="m-0 text-lg font-extrabold">반영 예정 요약</h3>
            <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
              {summary.map((item) => (
                <span
                  key={item.label}
                  className="inline-flex items-center gap-[5px] whitespace-nowrap text-[13px] font-bold"
                >
                  <span className={'inline-flex h-6 items-center rounded-sm px-2 text-xs ' + item.color}>
                    {item.label}
                  </span>
                  {item.count === undefined ? '—' : item.count + '건'}
                </span>
              ))}
            </div>
          </div>
          {!job && (
            <p role="status" className="basis-full text-sm text-(--ds-secondary)">
              JSON 파일을 선택하면 변경 내역을 확인할 수 있습니다.
            </p>
          )}
          <div className="ml-auto flex flex-wrap justify-end gap-2 max-sm:w-full max-sm:[&>.ant-btn]:flex-1 [&_.ant-btn]:min-h-11! [&_.ant-btn]:rounded-md! [&_.ant-btn]:px-3.5! [&_.ant-btn]:text-[13px] [&_.ant-btn]:font-bold">
            <Button disabled={busy || job?.status !== 'PREVIEW'} onClick={() => setDetails(true)}>
              상세 내역 보기
            </Button>
            <Button type="primary" disabled={busy || !canApply} onClick={() => setConfirm(true)}>
              적용하기
            </Button>
          </div>
        </div>
      )}
      <Modal
        open={details && !confirm}
        centered
        width={1268}
        className="max-xl:max-w-[min(590px,calc(100vw-24px))]!"
        footer={null}
        onCancel={() => setDetails(false)}
        classNames={{
          container:
            'max-h-[calc(100dvh-48px)] overflow-y-auto rounded-2xl bg-(--ds-workspaceSurface) p-4! sm:p-6! xl:p-9!',
        }}
        title={
          <>
            <Button
              type="text"
              aria-label="뒤로"
              icon={<img src={backIcon} alt="" />}
              onClick={() => setDetails(false)}
            />
            <span className="mt-3 block text-xl font-extrabold">파일 상세 내역</span>
          </>
        }
      >
        <div className="grid min-w-0 grid-cols-1 gap-4 pt-3">
          <p className="m-0 flex items-center gap-2 rounded-lg bg-(--ds-brandTintOnSurface) p-4">
            <img src={archiveIcon} alt="" />
            <strong className="shrink-0">대상 파일</strong>
            <span className="min-w-0 wrap-anywhere">{job?.fileName}</span>
          </p>
          <h2 className="m-0 text-lg font-extrabold">상세 내역</h2>
          <Tabs
            activeKey={tab}
            onChange={(value) => {
              setTab(value);
              setPage(1);
            }}
            items={[
              { key: 'all', label: `전체 ${total}` },
              { key: 'ADD', label: `추가 ${job?.counts.added ?? 0}` },
              { key: 'CHANGE', label: `변경 ${job?.counts.changed ?? 0}` },
              { key: 'ERROR', label: `오류 ${job?.counts.error ?? 0}` },
            ]}
          />
          {rowError ? (
            <Alert
              type="error"
              showIcon
              title="상세 내역을 불러오지 못했습니다."
              action={<Button onClick={() => setReload((value) => value + 1)}>다시 시도</Button>}
            />
          ) : (
            <>
              <Table<ImportRow>
                className={
                  settingsTableClass +
                  ' max-sm:hidden! max-xl:[&_.ant-table-cell]:px-2! [&_.ant-table-cell]:wrap-anywhere'
                }
                rowKey="rowNumber"
                loading={!rows}
                dataSource={rows?.items}
                scroll={{ x: 510 }}
                pagination={{
                  current: page,
                  pageSize,
                  total: rows?.totalElements,
                  onChange: setPage,
                  showSizeChanger: false,
                }}
                columns={[
                  { title: '라인', dataIndex: 'rowNumber', width: 48 },
                  { title: '판정', width: 62, render: (_, row) => <ImportRowStatus status={row.status} /> },
                  { title: '카테고리', render: () => category },
                  { title: '항목 식별자', render: (_, row) => <strong>{row.key ?? '—'}</strong> },
                  { title: '변경 상세 내용 (기존 → 파일)', render: (_, row) => <ImportRowChanges row={row} /> },
                ]}
              />
              <div className="sm:hidden">
                {!rows ? (
                  <p role="status" className="text-sm text-(--ds-secondary)">
                    상세 내역을 불러오는 중입니다.
                  </p>
                ) : rows.items.length ? (
                  <ul className="m-0 grid list-none divide-y divide-(--ds-border) rounded-lg border border-(--ds-border) p-0">
                    {rows.items.map((row) => (
                      <li key={row.rowNumber} className="grid min-w-0 gap-2 p-3 text-sm wrap-anywhere">
                        <div className="flex flex-wrap items-center gap-2 text-xs text-(--ds-secondary)">
                          <span>{row.rowNumber}행</span>
                          <ImportRowStatus status={row.status} />
                          <span>{category}</span>
                        </div>
                        <strong>{row.key ?? '—'}</strong>
                        <ImportRowChanges row={row} />
                      </li>
                    ))}
                  </ul>
                ) : (
                  <p className="text-sm text-(--ds-secondary)">표시할 내역이 없습니다.</p>
                )}
                {(rows?.totalElements ?? 0) > pageSize && (
                  <Pagination
                    className="mt-3 justify-center"
                    size="small"
                    current={page}
                    pageSize={pageSize}
                    total={rows?.totalElements}
                    onChange={setPage}
                    showSizeChanger={false}
                  />
                )}
              </div>
            </>
          )}
          <p className="m-0 flex items-center gap-2 rounded-lg bg-(--ds-brandTintOnSurface) p-3">
            <img src={infoIcon} alt="" />
            {job?.counts.error
              ? '오류가 있는 항목을 수정하고 파일을 다시 선택해 주세요.'
              : `설정을 적용하면 변경 ${count}건이 반영됩니다.`}
          </p>
          {error && !confirm && <Alert type="error" showIcon title={error} />}
          <div className="flex flex-wrap justify-end gap-3 [&_.ant-btn]:min-h-11">
            <Button onClick={() => setDetails(false)}>닫기</Button>
            <Button type="primary" disabled={!canApply || busy || !rows} onClick={() => setConfirm(true)}>
              설정 적용하기
            </Button>
          </div>
        </div>
      </Modal>
      <Modal
        open={confirm}
        centered
        width={483}
        className="max-xl:max-w-[min(382px,calc(100vw-24px))]!"
        footer={null}
        closable={!busy}
        keyboard={!busy}
        mask={{ closable: false }}
        onCancel={() => {
          if (!lock.current) setConfirm(false);
        }}
        classNames={{ container: 'rounded-xl border border-(--ds-border) bg-(--ds-workspaceSurface) p-6! max-sm:p-4!' }}
        title={
          <>
            <Button
              type="text"
              disabled={busy}
              aria-label="뒤로"
              icon={<img src={backIcon} alt="" />}
              onClick={() => setConfirm(false)}
            />
            <span className="mt-3 block text-xl font-extrabold">적용하시겠습니까?</span>
          </>
        }
      >
        <div className="grid gap-6 pt-4">
          <p className="m-0 grid gap-2 rounded-xl bg-(--ds-brandTintOnSurface) p-4">
            <img src={infoIcon} alt="" />
            적용하기를 누르면 {category} 변경 {count}건이 반영됩니다.
          </p>
          {error && <Alert type="error" showIcon title={error} />}
          <Button
            block
            type="primary"
            className="min-h-11"
            disabled={!canApply}
            loading={busy}
            onClick={() => void apply()}
          >
            적용하기
          </Button>
        </div>
      </Modal>
    </AdminSettingsPanel>
  );
}
