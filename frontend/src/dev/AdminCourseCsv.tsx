import { useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Table, Tabs } from 'antd';
import { ApiError } from '../features/auth/authApi.ts';
import { leaderApi } from '../features/leader/leaderApi.ts';
import { ConfirmDialog, FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { applyCourseCsv, cancelCourseCsv, previewCourseCsv } from './courseImportApi.ts';
import type { ImportRow, ImportStatus } from './courseImportApi.ts';
import './csv-import-preview.css';

type Review = Awaited<ReturnType<typeof previewCourseCsv>>;
const labels: Record<ImportStatus, string> = { ADD: '추가', CHANGE: '변경', UNCHANGED: '그대로', ERROR: '오류', MISSING: '파일에 없음' };
const changes: Record<string, string> = {
  externalKey: '외부 키', businessId: '사업', name: '과정명', startDate: '시작일', endDate: '종료일',
  capacity: '정원', lengthType: '과정 유형', orgUnitId: '소속 조직', assignees: '담당자 배정',
};

function displayChange(value: unknown) {
  if (value == null || value === '') return '—';
  if (Array.isArray(value)) return value.length ? value.length + '개 영역 배정' : '미배정';
  const text = String(value);
  return text === 'LONG' ? '장기' : text === 'SHORT' ? '단기' : text;
}

function errorTitle(error: unknown, fallback: string) {
  if (!(error instanceof ApiError)) return fallback;
  if (error.code === 'PREVIEW_STALE') return '검증 후 데이터가 변경되었습니다. Dry Run을 다시 실행해 주세요.';
  if (error.code === 'INVALID_IMPORT_STATE') return '검증 결과를 적용할 수 없습니다. Dry Run을 다시 실행해 주세요.';
  return error.status === 422 ? fallback : error.message;
}

export function AdminCourseCsv({ businessId, onBack }: { businessId: string; onBack: () => void }) {
  const picker = useRef<HTMLInputElement>(null);
  const lock = useRef(false);
  const [file, setFile] = useState<File>();
  const [review, setReview] = useState<Review>();
  const [tab, setTab] = useState('all');
  const [approved, approve] = useState(false);
  const [skipErrors, setSkipErrors] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const job = review?.job;
  const ready = job?.status === 'PREVIEW';
  const changed = job ? job.counts.added + job.counts.changed : 0;
  const canApply = ready && changed > 0 && approved && (!job.counts.error || skipErrors) && !busy;

  async function run(action: () => Promise<void>) {
    if (lock.current) return;
    lock.current = true;
    setError('');
    setBusy(true);
    try { await action(); }
    finally { lock.current = false; setBusy(false); }
  }

  function resetReview() {
    setReview(undefined);
    setTab('all');
    approve(false);
    setSkipErrors(false);
  }

  async function replaceFile(next: File) {
    await run(async () => {
      try {
        if (ready) await cancelCourseCsv(job);
        resetReview();
        setFile(undefined);
        if (!/\.csv$/i.test(next.name) || !next.size || next.size > 10 * 1024 * 1024) {
          setError('비어 있지 않은 10MB 이하의 CSV 파일을 선택해 주세요.');
        } else setFile(next);
      } catch (error) { setError(errorTitle(error, '이전 검증을 취소하지 못했습니다.')); }
    });
  }

  async function dryRun() {
    if (!file) return;
    await run(async () => {
      try {
        if (ready) await cancelCourseCsv(job);
        resetReview();
        setReview(await previewCourseCsv(file));
      } catch (error) { setError(errorTitle(error, 'CSV 형식과 필수 열을 확인해 주세요.')); }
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
      } catch (error) { setError(errorTitle(error, '검증을 취소하지 못했습니다.')); }
    });
  }

  async function apply() {
    if (!canApply || !review) return;
    await run(async () => {
      try { setReview({ ...review, job: await applyCourseCsv(review.job, skipErrors) }); }
      catch (error) { setError(errorTitle(error, '변경 내용을 적용하지 못했습니다.')); }
      finally { setConfirm(false); }
    });
  }

  async function downloadTemplate() {
    await run(async () => {
      try {
        const { items } = await leaderApi.lookups('areas', businessId);
        const headers = ['external_key', 'business', 'name', 'start_date', 'end_date', 'capacity', 'length_type', 'org_unit',
          ...items.filter(item => item.active).map(item => 'assignee_' + item.code)];
        const url = URL.createObjectURL(new Blob(['\uFEFF' + headers.join(',') + '\r\n'], { type: 'text/csv;charset=utf-8' }));
        const link = document.createElement('a');
        link.href = url;
        link.download = 'courses_template.csv';
        link.click();
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      } catch (error) { setError(errorTitle(error, 'CSV 양식을 만들지 못했습니다.')); }
    });
  }

  const rows = tab === 'MISSING' ? review?.missing ?? [] : (review?.rows ?? []).filter(row => tab === 'all' || row.status === tab);
  const counts = job ? { ADD: job.counts.added, CHANGE: job.counts.changed, UNCHANGED: job.counts.unchanged,
    ERROR: job.counts.error, MISSING: job.missingCoursesCount } : undefined;

  return <div className="csv-import">
    <Card title="파일 업로드" extra={<Button disabled={busy} onClick={() => void downloadTemplate()}>CSV 양식 다운로드</Button>}>
      <div className="csv-import-file">
        <div className="csv-import-drop">
          <strong>{file?.name ?? '가져올 CSV 파일을 선택해 주세요.'}</strong>
          <span className="ds-muted">UTF-8 · 최대 10MB</span>
          <input ref={picker} type="file" aria-label="CSV 파일" accept=".csv,text/csv" hidden disabled={busy}
            onChange={event => { const next = event.target.files?.[0]; event.target.value = ''; if (next) void replaceFile(next); }} />
          <Button disabled={busy} onClick={() => picker.current?.click()}>{file ? '파일 다시 선택' : '파일 선택'}</Button>
        </div>
        <div className="csv-import-validation">
          <strong>파일 사전 검증</strong>
          <span className="ds-muted">필수값 · 날짜 · 외부 키 · 담당자 확인</span>
          <Button type="primary" disabled={!file || busy} onClick={() => void dryRun()}>{review ? 'Dry Run 다시 실행' : 'Dry Run 실행'}</Button>
        </div>
      </div>
    </Card>
    {error && <Alert type="error" showIcon title={error} />}
    {job?.status === 'APPLIED' && <Alert type="success" showIcon title={'모의 적용 완료 · ' + changed + '건'} description="이 탭의 과정 목록에 반영했습니다." />}
    {job?.status === 'CANCELLED' && <Alert type="success" showIcon title="검증을 취소했습니다." />}
    <Card title="라인별 미리보기" extra={job ? '경고 ' + job.counts.warning + '건' : undefined}>
      {busy && !review ? <FeedbackState state="loading" title="CSV를 처리하고 있습니다." /> : !counts ? <FeedbackState state="empty" title="파일 선택 후 Dry Run을 실행해 주세요." /> : <>
        <Tabs activeKey={tab} onChange={setTab} items={[
          { key: 'all', label: '전체 ' + review?.rows.length },
          ...Object.entries(counts).map(([key, count]) => ({ key, label: labels[key as ImportStatus] + ' ' + count })),
        ]} />
        <Table<ImportRow> rowKey={row => row.status + '-' + row.rowNumber} size="middle"
          dataSource={rows} scroll={{ x: 680 }} pagination={{ pageSize: 10, showSizeChanger: false }}
          className="[&_.ant-table-thead_th]:bg-(--ds-primaryBg)!"
          columns={[
            { title: '라인', render: (_, row) => row.status === 'MISSING' ? '—' : row.rowNumber },
            { title: '판정', render: (_, row) => <StatusTag tone={row.status === 'ERROR' ? 'danger' : row.status === 'ADD' ? 'success' : row.status === 'CHANGE' ? 'warning' : 'info'}>{labels[row.status]}</StatusTag> },
            { title: '외부 키', render: (_, row) => row.key ?? '—' },
            { title: '검증 내용', render: (_, row) => {
              const issues = [...row.errors, ...row.warnings];
              if (row.status === 'MISSING') return '기존 과정 유지';
              return <div className="grid gap-1">
                {issues.map((issue, index) => <div key={index}>{issue.message}</div>)}
                {row.status === 'CHANGE' && row.changes.map(change => <div key={change.field}>
                  {changes[change.field] ?? change.field} · {displayChange(change.before)} → {displayChange(change.after)}
                </div>)}
                {row.status === 'ADD' && <span>신규 과정 · {displayChange(row.changes.find(change => change.field === 'name')?.after)}</span>}
                {row.status === 'UNCHANGED' && <span>변경 사항 없음</span>}
              </div>;
            } },
          ]} />
      </>}
    </Card>
    {ready && <div className="grid gap-2">
      {!!job.counts.error && <Checkbox checked={skipErrors} disabled={busy} onChange={event => { setSkipErrors(event.target.checked); approve(false); }}>오류 행을 제외하고 정상 행만 적용합니다.</Checkbox>}
      <Checkbox checked={approved} disabled={!changed || busy || (!!job.counts.error && !skipErrors)} onChange={event => approve(event.target.checked)}>검증 결과와 변경 내용을 확인했습니다.</Checkbox>
    </div>}
    <div className="flex flex-wrap justify-end gap-2">
      <Button disabled={busy} onClick={() => void cancel(true)}>목록으로</Button>
      {ready && <Button disabled={busy} onClick={() => void cancel(false)}>검증 취소</Button>}
      <Button type="primary" disabled={!canApply} onClick={() => setConfirm(true)}>최종 적용 승인</Button>
    </div>
    <ConfirmDialog open={confirm} title="검증한 과정을 적용할까요?" confirmLabel="적용 확인" onCancel={() => setConfirm(false)} onConfirm={apply}>
      <p>추가 {job?.counts.added ?? 0}건 · 변경 {job?.counts.changed ?? 0}건을 이 개발 탭에 반영합니다.</p>
      <p>파일에 없는 기존 과정은 유지됩니다.</p>
    </ConfirmDialog>
  </div>;
}
