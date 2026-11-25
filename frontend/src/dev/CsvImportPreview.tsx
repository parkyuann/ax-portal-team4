import { useRef, useState } from 'react';
import { Alert, Button, Checkbox, Table, Tabs } from 'antd';
import { ConfirmDialog, FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { applyCsvReview, CsvValidationError, csvTemplate, mockCourses, readCsv, reviewCsv } from './csvImportMock.ts';
import type { CsvRow, Verdict } from './csvImportMock.ts';
import download from './csv-import-assets/download.svg';
import { CourseCsvLayout, csvTableClass, csvTabsClass } from './CourseCsvLayout.tsx';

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
  const courses = useRef(businessId === 'business-1' ? mockCourses() : new Map<string, string[]>());
  const operation = useRef(false);
  const simulatedFailure = useRef(false);
  const [file, setFile] = useState<File>();
  const [rows, setRows] = useState<CsvRow[]>();
  const [tab, setTab] = useState('전체');
  const [busy, setBusy] = useState(false);
  const [approved, setApproved] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [applied, setApplied] = useState(0);
  const [finished, setFinished] = useState(false);
  const [checkedAt, setCheckedAt] = useState('');
  const scenario = new URLSearchParams(location.search).get('importState');
  const counts = (verdict: Verdict) => rows?.filter(row => row.verdict === verdict).length ?? 0;
  const errors = counts('오류');
  const changes = counts('추가') + counts('변경');
  const canApply = !!rows && !busy && !errors && changes > 0 && approved && !finished;
  async function selectFile(selected: File) {
    if (operation.current) return '현재 검증이 진행 중입니다.';
    operation.current = true;
    setBusy(true);
    try {
      await new Promise(resolve => setTimeout(resolve, 400));
      if (scenario === 'error' && !simulatedFailure.current) {
        simulatedFailure.current = true;
        throw new Error('mock dry run error');
      }
      const text = new TextDecoder('utf-8', { fatal: true }).decode(await selected.arrayBuffer());
      const records = readCsv(text);
      const result = reviewCsv(scenario === 'empty' ? [] : records, courses.current, businessId === 'business-1' ? '사업 1' : '사업 2');
      setFile(selected);
      setApproved(false); setApplied(0); setFinished(false); setTab('전체');
      setRows(result);
      setCheckedAt(new Date().toLocaleString('ko-KR', { dateStyle: 'short', timeStyle: 'short', hour12: false }));
    } catch (error) {
      if (error instanceof CsvValidationError) return error.message;
      if (error instanceof TypeError) return 'UTF-8 인코딩의 CSV 파일을 선택해 주세요.';
      return 'Dry Run 처리 중 오류가 발생했습니다. 다시 시도해 주세요.';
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
  return <>
    <CourseCsvLayout file={file} busy={busy} rowCount={rows?.length} uploadedAt={checkedAt} onFile={selectFile} onBack={onBack}
      action={rows && !finished && <Button type="primary" className="h-[38px]! rounded-md! text-[13px]! font-bold!" disabled={!changes || !!errors || busy} onClick={() => setConfirm(true)}>과정 적용하기</Button>}
      feedback={finished ? <Alert type="success" showIcon title={'목업 적용 완료 · ' + applied + '건'} description="현재 화면의 예시 데이터에 반영했습니다. 화면을 나가면 초기화됩니다." /> : undefined}>
      {rows && <>
        <Tabs className={csvTabsClass} activeKey={tab} onChange={setTab} items={['전체', '추가', '변경', '오류', ...(counts('그대로') ? ['그대로'] : [])].map(label => ({ key: label, label: label + ' ' + (label === '전체' ? rows.length : counts(label as Verdict)) }))} />
        <Table<CsvRow> className={csvTableClass} rowKey="line" size="small" pagination={false} scroll={{ x: 850 }} dataSource={rows.filter(row => tab === '전체' || row.verdict === tab)} locale={{ emptyText: <FeedbackState state="empty" title="검증 결과가 없습니다." description="파일과 선택한 판정을 확인해 주세요." /> }} columns={[
          { title: '라인', dataIndex: 'line', width: '10%' },
          { title: '판정', dataIndex: 'verdict', width: '10%', render: (value: Verdict) => <StatusTag tone={value === '오류' ? 'danger' : value === '추가' ? 'success' : value === '변경' ? 'warning' : 'info'} lightProgress={value === '변경'}>{value}</StatusTag> },
          { title: '과정명 / 외부키', width: '20%', render: (_, row) => <>{row.fields[2]}<br /><small>{row.fields[0] || '외부키 없음'}</small></> },
          { title: '기간', width: '20%', render: (_, row) => row.fields[3] + ' ~ ' + row.fields[4] },
          { title: '담당자', width: '20%', render: (_, row) => row.assignees || '미배정' },
          { title: '검증 내용', render: (_, row) => <span className={row.verdict === '오류' ? 'text-(--ds-danger)' : undefined}>{row.detail}</span> },
        ]} />
      </>}
    </CourseCsvLayout>
    <div className="mt-4 flex justify-end min-[1280px]:mx-6"><CsvTemplateButton businessId={businessId} /></div>
    <ConfirmDialog open={confirm} title="검증한 내용을 적용할까요?" confirmLabel="적용 확인" confirmDisabled={!canApply}
      onCancel={() => { setConfirm(false); setApproved(false); }} onConfirm={apply}>
      <p>추가 {counts('추가')}건 · 변경 {counts('변경')}건을 현재 사업의 목업 데이터에 적용합니다.</p>
      <p>외부키가 같은 과정은 변경하며, 이번 파일에 없는 과정은 유지합니다.</p>
      <Checkbox checked={approved} onChange={event => setApproved(event.target.checked)}>검증 결과와 변경 내용을 확인했습니다.</Checkbox>
    </ConfirmDialog>
  </>;
}
