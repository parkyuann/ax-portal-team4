import { useState } from 'react';
import { Alert, Button, Card, Drawer, Input, Progress, Select, Space, Table, Tabs, Tag } from 'antd';
import { FeedbackState } from '../shared/design-system/index.ts';
import { isCompleted } from '../features/tasks/taskStatus.ts';
import { readPreviewCourses } from './coursePreviewStore.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { coursePreviewUrl } from './coursePreview.ts';
import { emptyReportFilter, filterReport, isOverdue, kstDate, reportCounts, reportCsv, reportRows, reviewLabel, type ReportFilter, type ReportRow } from './complianceReport.ts';

export function ComplianceReportPreview({ businessId, onNavigate }: { businessId: string; onNavigate?: (menu: string) => void }) {
  const { scenario, retry } = usePreviewLoadState('listState');
  const [filter, setFilter] = useState<ReportFilter>(emptyReportFilter);
  const [draft, setDraft] = useState(filter);
  const [tab, setTab] = useState('incomplete');
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<ReportRow>();
  const [at, setAt] = useState(() => new Date());
  let all: ReportRow[] = [], failed = false;
  try { if (scenario === 'ready') all = reportRows(readPreviewCourses(sessionStorage), businessId); } catch { failed = true; }
  const day = kstDate(at);
  const timestamp = at.toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', hour12: false }) + ' KST';
  const scope = `${businessId === 'business-1' ? '사업 1' : '사업 2'} · 해당 사업 전체 조직/영역 (관리자 목업)`;
  const rows = filterReport(all, filter), counts = reportCounts(rows, day);
  const detail = rows.filter(r => tab === 'overdue' ? isOverdue(r, day) : !isCompleted(r))
    .sort((a, b) => (a.dueDate ?? '9999').localeCompare(b.dueDate ?? '9999') || a.key.localeCompare(b.key));
  const options = (key: 'org' | 'area' | 'assigneeName') => [...new Set(all.map(r => r[key] ?? '미배정'))].map(value => ({ value, label: value }));
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  function download() {
    const url = URL.createObjectURL(new Blob([reportCsv(rows, filter, timestamp, scope)], { type: 'text/csv;charset=utf-8' }));
    const link = document.createElement('a'); link.href = url; link.download = `compliance-${day}.csv`; link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const columns = [
    { title: '업무 / 과정', render: (_: unknown, r: ReportRow) => <Button type="link" onClick={() => setSelected(r)}>{r.title}<br />{r.course}</Button> },
    { title: '조직 / 영역', render: (_: unknown, r: ReportRow) => <>{r.org}<br />{r.area}</> },
    { title: '담당자', render: (_: unknown, r: ReportRow) => r.assigneeName ?? '미배정' },
    { title: '마감일 ↑', render: (_: unknown, r: ReportRow) => r.dueDate ?? '마감 없음' },
    { title: '상태', render: (_: unknown, r: ReportRow) => isOverdue(r, day) ? '기한 경과' : '미완료' },
    { title: '리더 확인', render: (_: unknown, r: ReportRow) => reviewLabel(r) },
  ];
  return <div className="admin-home">
    <Tabs activeKey="compliance" onChange={onNavigate} items={[{ key: "compliance", label: "이행 현황" }, { key: "audit", label: "감사 로그", disabled: !onNavigate }, { key: "statistics", label: "AI 질문 통계", disabled: !onNavigate }]} />
    <Space wrap><Tag>F33 권장 · OP07 · 개발용 목업</Tag><Button onClick={download} disabled={scenario !== 'ready' || failed || !rows.length}>완료/확인 현황 CSV 다운로드</Button></Space>
    <p>{scope}<br />기준 시각: {timestamp} · 마감일 기준 집계</p>
    <Alert type="info" showIcon title="마감 없는 업무는 기간 미지정 시 포함하며, 시작일 또는 종료일 지정 시 제외합니다. CSV는 적용된 필터의 완료·미완료 전체를 내보냅니다." />
    <Card title="조회 조건">
      <Space wrap align="end">
        <label>마감 시작일<Input aria-label="마감 시작일" type="date" value={draft.from} onChange={e => setDraft({ ...draft, from: e.target.value })} /></label>
        <label>마감 종료일<Input aria-label="마감 종료일" type="date" value={draft.to} onChange={e => setDraft({ ...draft, to: e.target.value })} /></label>
        {(['org', 'area', 'course', 'assignee'] as const).map((key, i) => <label key={key}>{['조직', '영역', '과정', '담당자'][i]}<Select aria-label={['조직', '영역', '과정', '담당자'][i]} style={{ width: 170 }} value={draft[key]} onChange={v => setDraft({ ...draft, [key]: v })} options={[{ value: '', label: '전체' }, ...(key === 'course' ? [...new Map(all.map(r => [r.courseId, { value: r.courseId, label: r.course }])).values()] : options(key === 'assignee' ? 'assigneeName' : key))]} /></label>)}
        <Button type="primary" disabled={invalid} onClick={() => { setFilter(draft); setPage(1); setAt(new Date()); }}>조회</Button>
        <Button onClick={() => { setDraft(emptyReportFilter); setFilter(emptyReportFilter); setTab('incomplete'); setPage(1); setAt(new Date()); }}>필터 초기화</Button>
      </Space>{invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
    </Card>
    {scenario === 'loading' || scenario === 'error' || failed ? <FeedbackState state={failed ? 'error' : scenario as 'loading' | 'error'} title={failed ? '저장된 과정 데이터를 읽지 못했습니다. 원본 데이터를 확인한 후 재시도하세요.' : undefined} onRetry={retry} /> : !all.length ? <FeedbackState state="empty" title="집계할 업무 데이터가 없습니다." /> : !rows.length ? <FeedbackState state="empty" title="조회 조건에 맞는 업무가 없습니다. 필터를 초기화해 주세요." /> : <>
      <section className="admin-home-metrics">{[['전체', counts.total], ['완료', counts.done], ['미완료', counts.incomplete], ['기한 경과', counts.overdue]].map(([label, value]) => <Card key={label}><p>{label}</p><strong>{value}건</strong></Card>)}</section>
      <Card title="조직 · 영역별 진행률 / 요약">
        <Table rowKey="key" pagination={false} scroll={{ x: 650 }} dataSource={[...new Set(rows.map(r => JSON.stringify([r.org, r.area])))].map(key => { const [org, area] = JSON.parse(key) as string[]; return { key, org, area, ...reportCounts(rows.filter(r => r.org === org && r.area === area), day) }; })} columns={[
          { title: '조직', dataIndex: 'org' }, { title: '영역', dataIndex: 'area' }, { title: '전체', dataIndex: 'total' }, { title: '완료', dataIndex: 'done' }, { title: '미완료', dataIndex: 'incomplete' }, { title: '기한 경과', dataIndex: 'overdue' }, { title: '진행률', dataIndex: 'rate', render: value => <Progress percent={value} size="small" /> },
        ]} />
      </Card>
      <Card title="미완료 상세 · 마감일 오름차순">
        <Tabs activeKey={tab} onChange={v => { setTab(v); setPage(1); }} items={[{ key: 'incomplete', label: `미완료 전체 (${counts.incomplete})` }, { key: 'overdue', label: `기한 경과 (${counts.overdue})` }]} />
        <Table rowKey="key" dataSource={detail} columns={columns} scroll={{ x: 900 }} pagination={{ current: page, pageSize: 10, showSizeChanger: false, onChange: setPage }} locale={{ emptyText: '해당 미완료 업무가 없습니다.' }} />
      </Card>
    </>}
    <Drawer open={!!selected} onClose={() => setSelected(undefined)} title="관련 과정 / 할 일 상세" size="large">
      {selected && <><h3>{selected.course}</h3><p>{selected.org} · {selected.area}</p><Button href={coursePreviewUrl(location.href, businessId, selected.courseId).href} target="_blank" rel="noopener noreferrer">과정 전체 상세 열기 (새 탭)</Button><h4>{selected.title}</h4><p>담당자: {selected.assigneeName ?? '미배정'}</p><p>마감일: {selected.dueDate ?? '마감 없음'}</p><p>업무 상태: {selected.status} · {reviewLabel(selected)}</p><p>{selected.description}</p><p>기준일: {selected.baseDate ?? '없음'} / 조정 전: {selected.rawDate ?? '없음'}</p><p>{selected.shiftReason}</p><Button onClick={() => setSelected(undefined)}>이행 목록으로 복귀 (필터·페이지 유지)</Button></>}
    </Drawer>
  </div>;
}
