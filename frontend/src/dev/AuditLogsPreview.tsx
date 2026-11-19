import { useEffect, useState } from 'react';
import { Alert, Button, Card, DatePicker, Descriptions, Input, Select, Table } from 'antd';
import dayjs from 'dayjs';
import userIcon from './admin-home-assets/report-user.svg';
import { ReportLayout, reportCard, reportTable } from './ReportLayout.tsx';
import type { Task } from '../features/tasks/types.ts';
import { FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { auditLogToRow, auditPageSize, listAuditLogs } from './auditApi.ts';
import type { AuditRow } from './auditLogs.ts';
import { auditExamples, auditLabels, auditActions, emptyAuditFilter, filterAudit, sortAudit, taskAudit, userAudit } from './auditLogs.ts';
export function AuditLogsPreview({ businessId, auditBusinessId, tasks, onNavigate, useAuditApi }: { useAuditApi: boolean; businessId: string; auditBusinessId: string; tasks: Task[]; onNavigate: (menu: string) => void }) {
  const { scenario, retry } = usePreviewLoadState('auditState');
  const [draft, setDraft] = useState(emptyAuditFilter), [filter, setFilter] = useState(emptyAuditFilter);
  const [page, setPage] = useState(1), [selected, setSelected] = useState<string>();
  const [revision, refresh] = useState(0);
  const [remote, setRemote] = useState<{ rows: AuditRow[]; total: number }>();
  const [loadError, setLoadError] = useState(false);

  useEffect(() => {
    if (!useAuditApi) return;
    const controller = new AbortController();
    setRemote(undefined);
    setLoadError(false);
    void listAuditLogs({ businessId: auditBusinessId, action: filter.action, from: filter.from, to: filter.to, page }, controller.signal)
      .then(result => {
        if (!controller.signal.aborted) setRemote({ rows: result.items.map(auditLogToRow), total: result.totalElements });
      })
      .catch(() => { if (!controller.signal.aborted) setLoadError(true); });
    return () => controller.abort();
  }, [useAuditApi, auditBusinessId, filter, page, revision]);

  let all = useAuditApi ? [] : auditExamples(businessId), failed = false, legacy = false;
  try {
    if (!useAuditApi) {
      const saved = JSON.parse(sessionStorage.getItem('itlab.admin-users-preview.v1.' + businessId) ?? 'null');
      legacy = !!saved?.history?.some((c: { createdAt?: string }) => !c.createdAt);
      all = sortAudit([...all, ...taskAudit(tasks, businessId), ...userAudit(saved, businessId)]);
    }
  } catch { failed = true; }
  if (scenario === 'empty') all = [];
  const rows = useAuditApi ? remote?.rows ?? [] : filterAudit(all, filter);
  const total = useAuditApi ? remote?.total ?? 0 : rows.length;
  const currentPage = useAuditApi ? page : Math.min(page, Math.max(1, Math.ceil(total / auditPageSize)));
  const viewState = useAuditApi ? loadError ? 'error' : remote ? 'ready' : 'loading' : scenario;
  const detail = rows.find(r => r.id === selected);
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  const time = (v: string) => new Date(v).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', hour12: false }) + ' KST';
  return <ReportLayout active="audit" onNavigate={onNavigate} title="감사 로그"
    description="일정·권한·삭제와 완료 취소·승인 해제의 변경 이력을 추적합니다.">
    <div className="flex flex-wrap items-center gap-3">
      <DatePicker.RangePicker aria-label="감사 기간" placeholder={['시작일', '종료일']}
        value={[draft.from ? dayjs(draft.from) : null, draft.to ? dayjs(draft.to) : null]}
        allowEmpty={[true, true]} onChange={(_, dates) => setDraft({ ...draft, from: dates[0], to: dates[1] })} />
      <Select aria-label="이벤트" className="min-w-28" value={draft.action} onChange={action => setDraft({ ...draft, action })} options={[{ value: '', label: '이벤트 전체' }, ...auditActions.map(value => ({ value, label: auditLabels[value] }))]} />
      {!useAuditApi && <>
      <Select aria-label="조직" className="min-w-28" value={draft.org} onChange={org => setDraft({ ...draft, org })} options={[{ value: '', label: '조직 전체' }, ...[...new Set(all.map(r => r.org))].map(value => ({ value, label: value }))]} />
      {(['area', 'course'] as const).map((key, index) => {
        const label = index ? '과정' : '영역';
        return <Select key={key} aria-label={label} className="min-w-28" value={draft[key]}
          onChange={value => setDraft({ ...draft, [key]: value })}
          options={[{ value: '', label: label + ' 전체' }, ...[...new Set(all.flatMap(row => row[key] ? [row[key]] : []))].map(value => ({ value, label: value }))]} />;
      })}
      <Input aria-label="실행자 검색" placeholder="실행자 ID / 시스템" className="max-w-40" value={draft.actor} onChange={e => setDraft({ ...draft, actor: e.target.value })} />
      </>}
      <Button type="primary" disabled={invalid} onClick={() => { setFilter(draft); setPage(1); refresh(v => v + 1); }}>조회하기</Button>{Object.values(draft).some(Boolean) && <Button onClick={() => { setFilter(emptyAuditFilter); setDraft(emptyAuditFilter); setPage(1); }}>초기화</Button>}
    </div>
    {invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
    {legacy && <Alert type="warning" title="시각이 누락된 이전 기록은 목록에서 제외했습니다." />}
    <div className={detail ? 'grid min-w-0 items-start gap-5 2xl:grid-cols-[minmax(0,1fr)_minmax(280px,30%)]' : 'grid min-w-0 gap-5'}>
    {viewState === 'loading' || viewState === 'error' || failed ? <FeedbackState state={failed ? 'error' : viewState as 'loading' | 'error'} onRetry={() => { retry(); refresh(v => v + 1); }} /> : <Card title="감사 이벤트 목록" extra={`전체 ${total}건`} className={reportCard}><Table className={reportTable} rowClassName={row => row.id === selected ? "[&>td]:bg-(--ds-subtle)!" : ""} size="small" rowKey="id" dataSource={rows} scroll={{ x: 750 }} pagination={{ current: currentPage, pageSize: auditPageSize, total, showSizeChanger: false, onChange: setPage }} locale={{ emptyText: <FeedbackState state="empty" title={(all.length || filter.from || filter.to || filter.action) ? '검색 결과가 없습니다.' : '전체 감사 기록이 없습니다.'} /> }} columns={[
      { title: '시각', render: (_, row) => <strong>{time(row.createdAt)}</strong> },
      { title: '이벤트', render: (_, row) => row.action === 'SCHEDULE'
        ? <span className="rounded bg-(--ds-primaryBg) px-2 py-1 text-xs font-semibold text-(--ds-brand)">{auditLabels[row.action]}</span>
        : <StatusTag tone={row.action === 'DELETE' ? 'danger' : row.action === 'CANCEL' ? 'warning' : 'info'}>{auditLabels[row.action] ?? row.action}</StatusTag> },
      { title: '담당자', render: (_, row) => row.actorId
        ? <span className="flex items-center gap-2"><span className="grid size-5 shrink-0 place-items-center rounded-full bg-(--ds-subtle)"><img src={userIcon} alt="" /></span>{row.actorId}</span>
        : '시스템' },
      { title: '대상 / 적용 범위', render: (_, row) => <>{row.targetType} · {row.targetId}<span className="block text-xs text-(--ds-secondary)">{row.org}</span></> },
      { title: '결과', render: (_, row) => <Button size="small" onClick={() => setSelected(row.id)}>기록 보기</Button> },
    ]} /></Card>}
    {detail && <Card className={reportCard} title="이벤트 상세" extra={<Button size="small" onClick={() => setSelected(undefined)}>닫기</Button>}>
      <Descriptions column={1} items={[
        { key: 'id', label: '식별값', children: detail.id }, { key: 'actor', label: 'actor', children: detail.actorId ?? (detail.source.startsWith('기존 사용자') ? '실행자 미기록' : '시스템') }, { key: 'time', label: 'time', children: time(detail.createdAt) }, { key: 'business', label: '사업', children: businessId }, { key: 'scope', label: '적용 범위', children: [detail.org, detail.area].filter(Boolean).join(' / ') }, { key: 'target', label: '대상 업무 / 과정', children: `${detail.targetType} / ${detail.targetId}${detail.course ? ' · ' + detail.course : ''}` }, { key: 'source', label: '출처', children: detail.source }, { key: 'reason', label: '사유', children: detail.reason }, { key: 'related', label: '연관 기록', children: detail.related ?? '미기록' },
      ]} /><div className="mt-4 rounded-lg bg-(--ds-primaryBg) p-3"><h4>변경 전 → 변경 후</h4>{detail.changes.length ? detail.changes.map(c => <p key={c.field}>{c.field}: {c.before} → {c.after}</p>) : <p>변경 전후 값 미기록</p>}</div>
    </Card>}
    </div>
  </ReportLayout>;
}
