import { useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Table, Tabs } from 'antd';
import { ConfirmDialog, FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { applyCsvReview, CsvValidationError, csvTemplate, mockCourses, readCsv, reviewCsv } from './csvImportMock.ts';
import type { CsvRow, Verdict } from './csvImportMock.ts';
import download from './csv-import-assets/download.svg';
import upload from './csv-import-assets/upload.svg';
import info from './csv-import-assets/info.svg';
import './csv-import-preview.css';

export function downloadCsvTemplate(businessId: string) {
  const template = businessId === 'business-2' ? csvTemplate.replaceAll('사업 1', '사업 2') : csvTemplate;
  const url = URL.createObjectURL(new Blob(['\uFEFF' + template], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = 'courses_sample.csv';
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
export function CsvTemplateButton({ businessId }: { businessId: string }) {
  return <Button icon={<img src={download} alt="" width={13} height={13} />} onClick={() => downloadCsvTemplate(businessId)}>CSV 양식 다운로드</Button>;
}

export function CsvImportPreview({ businessId, onBack }: { businessId: string; onBack: () => void }) {
  const input = useRef<HTMLInputElement>(null);
  const courses = useRef(businessId === 'business-1' ? mockCourses() : new Map<string, string[]>());
  const operation = useRef(false);
  const simulatedFailure = useRef(false);
  const [file, setFile] = useState<File>();
  const [rows, setRows] = useState<CsvRow[]>();
  const [tab, setTab] = useState('전체');
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState('');
  const [validation, setValidation] = useState('');
  const [approved, setApproved] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [applied, setApplied] = useState(0);
  const [finished, setFinished] = useState(false);
  const [checkedAt, setCheckedAt] = useState('');
  const scenario = new URLSearchParams(location.search).get('importState');
  const counts = (verdict: Verdict) => rows?.filter(row => row.verdict === verdict).length ?? 0;
  const errors = counts('오류');
  const changes = counts('추가') + counts('변경');
  const canApply = !!rows && !busy && !failure && !validation && !errors && changes > 0 && approved && !finished;
  function selectFile(next?: File) {
    if (!next || operation.current) return;
    setFile(next); setRows(undefined); setFailure(''); setValidation(''); setApproved(false); setApplied(0); setFinished(false); setTab('전체'); setCheckedAt('');
    if (!/\.csv$/i.test(next.name)) setValidation('CSV 파일을 선택해 주세요.');
    else if (!next.size) setValidation('빈 파일입니다. CSV 양식을 확인해 주세요.');
    else if (next.size > 10 * 1024 * 1024) setValidation('10 MB 이하의 파일을 선택해 주세요.');
  }
  async function dryRun() {
    if (!file || validation || operation.current) return;
    operation.current = true;
    setBusy(true); setFailure(''); setRows(undefined); setApproved(false); setApplied(0); setFinished(false); setTab('전체');
    try {
      await new Promise(resolve => setTimeout(resolve, 400));
      if (scenario === 'error' && !simulatedFailure.current) {
        simulatedFailure.current = true;
        throw new Error('mock dry run error');
      }
      const text = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer());
      const records = readCsv(text);
      setRows(reviewCsv(scenario === 'empty' ? [] : records, courses.current, businessId === 'business-1' ? '사업 1' : '사업 2'));
      setCheckedAt(new Date().toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', hour12: false }));
    } catch (error) {
      if (error instanceof CsvValidationError) setValidation(error.message);
      else if (error instanceof TypeError) setValidation('UTF-8 인코딩의 CSV 파일을 선택해 주세요.');
      else setFailure('Dry Run 처리 중 오류가 발생했습니다. 다시 시도해 주세요.');
    } finally { operation.current = false; setBusy(false); }
  }
  async function apply() {
    if (!canApply || operation.current) return;
    operation.current = true;
    try {
      await new Promise(resolve => setTimeout(resolve, 400));
      if (scenario === 'apply-error' && !simulatedFailure.current) {
        simulatedFailure.current = true;
        throw new Error('mock apply error');
      }
      courses.current = applyCsvReview(rows ?? [], courses.current);
      setApplied(changes); setFinished(true); setConfirm(false); setApproved(false);
    } finally { operation.current = false; }
  }
  return <div className="csv-import">
    <div className="csv-import-steps" aria-label="가져오기 단계">
      <StatusTag tone={file && !validation ? 'success' : 'info'}>{file && !validation ? '파일 선택 완료' : '파일 선택'}</StatusTag><span>→</span>
      <StatusTag tone={rows ? 'warning' : 'info'}>Dry Run 검토</StatusTag><span>→</span>
      <StatusTag tone={finished ? 'success' : 'info'}>{finished ? '최종 적용 완료' : '최종 적용 승인 대기'}</StatusTag>
    </div>
    <Card title="가져올 파일" extra={<span className="ds-muted">UTF-8 · CSV</span>}>
      <div className="csv-import-file">
        <div className="csv-import-drop">
          <img src={upload} alt="" width={23} height={23} />
          <strong>{file?.name ?? '가져올 CSV 파일을 선택해 주세요.'}</strong>
          <span className="ds-muted">{file ? (file.size / 1024).toFixed(1) + ' KB · ' : ''}UTF-8 · 최대 10 MB</span>
          <input ref={input} aria-label="CSV 파일" type="file" accept=".csv,text/csv" hidden disabled={busy} onChange={event => { selectFile(event.target.files?.[0]); event.target.value = ''; }} />
          <Button disabled={busy} onClick={() => input.current?.click()}>파일 선택</Button>
        </div>
        <div className="csv-import-validation">
          <strong>{checkedAt ? '최근 검증 · ' + checkedAt : '파일 사전 검증'}</strong>
          <span className="ds-muted">필수값 · 날짜 범위 · 외부키 · 담당자 확인</span>
          <Button disabled={busy} onClick={() => input.current?.click()}>파일 다시 선택</Button>
          <Button type="primary" loading={busy} disabled={!file || !!validation} onClick={dryRun}>{rows ? 'Dry Run 다시 실행' : 'Dry Run 실행'}</Button>
        </div>
      </div>
      {validation && <Alert type="error" showIcon title="파일 검증 실패" description={validation} />}
    </Card>
    <div className="csv-import-summary">
      {(['추가', '변경', '오류', '적용'] as const).map((label, i) => <Card key={label}><span className="ds-muted">{label}</span><div><strong className={'csv-count-' + i}>{label === '적용' ? applied : counts(label)}</strong><small className="ds-muted">{['신규 과정', '기존 과정 수정', '확인 필요', finished ? '목업 적용 완료' : '실제 변경 없음'][i]}</small></div></Card>)}
    </div>
    <Card title="라인별 미리보기" extra={<span className="ds-muted">데이터 행 기준 · 헤더 제외</span>}>
      {busy ? <FeedbackState state="loading" title="Dry Run 검증 중입니다." /> : failure ? <FeedbackState state="error" title={failure} onRetry={dryRun} /> : rows ? <>
        <Tabs activeKey={tab} onChange={setTab} items={['전체', '추가', '변경', '그대로', '오류'].map(label => ({ key: label, label: label + ' ' + (label === '전체' ? rows.length : counts(label as Verdict)) }))} />
        <Table<CsvRow> rowKey="line" size="small" pagination={false} scroll={{ x: 850 }} dataSource={rows.filter(row => tab === '전체' || row.verdict === tab)} locale={{ emptyText: <FeedbackState state="empty" title="검증 결과가 없습니다." description="파일과 선택한 판정을 확인해 주세요." /> }} columns={[
          { title: '라인', dataIndex: 'line', width: 60 },
          { title: '판정', dataIndex: 'verdict', width: 90, render: (value: Verdict) => <StatusTag tone={value === '오류' ? 'danger' : value === '추가' ? 'success' : value === '변경' ? 'warning' : 'info'}>{value}</StatusTag> },
          { title: '과정명 / 외부키', render: (_, row) => <>{row.fields[2]}<br /><small>{row.fields[0] || '외부키 없음'}</small></> },
          { title: '기간', width: 215, render: (_, row) => row.fields[3] + ' ~ ' + row.fields[4] },
          { title: '담당자', render: (_, row) => row.assignees || '미배정' },
          { title: '검증 내용', render: (_, row) => <span className={row.verdict === '오류' ? 'csv-import-error' : undefined}>{row.detail}</span> },
        ]} />
      </> : <FeedbackState state="empty" title="파일 선택 후 Dry Run을 실행해 주세요." />}
    </Card>
    {errors > 0 && <div className="csv-import-notice" role="alert"><img src={info} alt="" width={14} height={14} />오류 {errors}건이 확인되어 최종 적용 승인을 보류한 상태입니다. 파일을 수정한 뒤 다시 검증해 주세요.</div>}
    {finished && <Alert type="success" showIcon title={'목업 적용 완료 · ' + applied + '건'} description="현재 화면의 예시 데이터에 반영했습니다. 같은 파일을 다시 검증하면 그대로 판정을 확인할 수 있습니다. 화면을 나가면 초기화됩니다." />}
    <div className="csv-import-bottom">
      <Checkbox checked={approved} disabled={!rows || !changes || !!errors || busy || finished || !!failure} onChange={event => setApproved(event.target.checked)}>검증 결과와 변경 내용을 확인하고 최종 적용을 승인합니다.</Checkbox>
      <div><Button disabled={busy} onClick={onBack}>목록으로</Button><Button type="primary" disabled={!canApply} onClick={() => setConfirm(true)}>{errors ? '최종 적용 승인 · 보류' : '최종 적용 승인'}</Button></div>
    </div>
    <p className="ds-muted">예시 데이터 · 서버 저장과 API 연동은 후속 단계에서 연결합니다.</p>
    <ConfirmDialog open={confirm} title="검증한 내용을 적용할까요?" confirmLabel="적용 확인" onCancel={() => setConfirm(false)} onConfirm={apply}>
      <p>추가 {counts('추가')}건 · 변경 {counts('변경')}건을 현재 사업의 목업 데이터에 적용합니다.</p><p>외부키가 같은 과정은 변경하며, 이번 파일에 없는 과정은 유지합니다.</p>
    </ConfirmDialog>
  </div>;
}
