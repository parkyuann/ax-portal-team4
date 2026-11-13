import { useState } from 'react';
import { Alert, Button, Card, Descriptions, Input, Select, Space, Table, Tabs } from 'antd';
import type { Task } from '../features/tasks/types.ts';
import { FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { auditExamples, auditLabels, auditActions, emptyAuditFilter, filterAudit, sortAudit, taskAudit, userAudit } from './auditLogs.ts';
export function AuditLogsPreview({ businessId, tasks, onNavigate }: { businessId: string; tasks: Task[]; onNavigate: (menu: string) => void }) {
  const { scenario, retry } = usePreviewLoadState('auditState');
  const [draft, setDraft] = useState(emptyAuditFilter), [filter, setFilter] = useState(emptyAuditFilter);
  const [page, setPage] = useState(1), [selected, setSelected] = useState<string>();
  const [, refresh] = useState(0);
  let all = auditExamples(businessId), failed = false, legacy = false;
  try {
    const saved = JSON.parse(sessionStorage.getItem('itlab.admin-users-preview.v1.' + businessId) ?? 'null');
    legacy = !!saved?.history?.some((c: { createdAt?: string }) => !c.createdAt);
    all = sortAudit([...all, ...taskAudit(tasks, businessId), ...userAudit(saved, businessId)]);
  } catch { failed = true; }
  if (scenario === 'empty') all = [];
  const rows = filterAudit(all, filter), currentPage = Math.min(page, Math.max(1, Math.ceil(rows.length / 10)));
  const detail = rows.find(r => r.id === selected);
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  const time = (v: string) => new Date(v).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', hour12: false }) + ' KST';
  return <div className="admin-home">
    <Tabs activeKey="audit" onChange={onNavigate} items={[{ key: 'compliance', label: '이행 현황' }, { key: 'audit', label: '감사 로그' }, { key: 'statistics', label: 'AI 질문 통계' }]} />
    <Alert type="info" showIcon title="F19 · OPS05 조회 전용 목업. 결과는 API 계약에 없으며 서버 수집·성공/실패 여부를 검증하지 않습니다. 자유 입력 값은 표시·검색하지 않습니다." />
    {legacy && <Alert type="warning" title="이전 사용자 이력의 시각·실행자 계약이 불완전하여 목록에서 제외했습니다. 원본은 보존합니다." />}
    <Card title="조회 조건"><Space wrap align="end">
      {(['from', 'to'] as const).map((key, i) => <label key={key}>{i ? '종료일 (KST)' : '시작일 (KST)'}<Input type="date" aria-label={i ? '감사 종료일' : '감사 시작일'} value={draft[key]} onChange={e => setDraft({ ...draft, [key]: e.target.value })} /></label>)}
      <Select aria-label="이벤트" style={{ width: 160 }} value={draft.action} onChange={action => setDraft({ ...draft, action })} options={[{ value: '', label: '전체 이벤트' }, ...auditActions.map(value => ({ value, label: auditLabels[value] }))]} />
      <Select aria-label="조직" style={{ width: 170 }} value={draft.org} onChange={org => setDraft({ ...draft, org })} options={[{ value: '', label: '전체 조직' }, ...[...new Set(all.map(r => r.org))].map(value => ({ value, label: value }))]} />
      <Input aria-label="실행자 검색" placeholder="실행자 ID / 시스템" style={{ width: 180 }} value={draft.actor} onChange={e => setDraft({ ...draft, actor: e.target.value })} />
      <Button type="primary" disabled={invalid} onClick={() => { setFilter(draft); setPage(1); refresh(v => v + 1); }}>조회</Button><Button onClick={() => { setFilter(emptyAuditFilter); setDraft(emptyAuditFilter); setPage(1); }}>초기화</Button>
    </Space>{invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}</Card>
    {scenario === 'loading' || scenario === 'error' || failed ? <FeedbackState state={failed ? 'error' : scenario as 'loading' | 'error'} onRetry={() => { retry(); refresh(v => v + 1); }} /> : <div className="audit-columns"><Card title={`감사 기록 ${rows.length}건`}><Table rowKey="id" dataSource={rows} scroll={{ x: 750 }} pagination={{ current: currentPage, pageSize: 10, showSizeChanger: false, onChange: setPage }} locale={{ emptyText: <FeedbackState state="empty" title={all.length ? '검색 결과가 없습니다.' : '전체 감사 기록이 없습니다.'} /> }} columns={[
      { title: '시각', render: (_, r) => time(r.createdAt) }, { title: '이벤트', render: (_, r) => <Button type="link" onClick={() => setSelected(r.id)}>{auditLabels[r.action]}</Button> }, { title: '실행자', render: (_, r) => r.actorId ?? (r.source.startsWith('기존 사용자') ? '실행자 미기록' : '시스템') }, { title: '대상 · Scope', render: (_, r) => <>{r.targetType} · {r.targetId}<br />{r.org}<br />{r.source}</> }, { title: '결과', render: () => '계약에 결과 없음' },
    ]} /></Card><Card title="선택 이벤트 상세" extra={selected ? <Button onClick={() => setSelected(undefined)}>닫기</Button> : undefined}>
      {!detail ? <p role="status">{selected ? '선택 기록이 현재 조회 결과에 없습니다. 목록에서 다시 선택하세요.' : '목록의 이벤트를 선택하세요.'}</p> : <><Descriptions column={1} items={[
        { key: 'id', label: '식별값', children: detail.id }, { key: 'actor', label: 'actor', children: detail.actorId ?? (detail.source.startsWith('기존 사용자') ? '실행자 미기록' : '시스템') }, { key: 'time', label: 'time', children: time(detail.createdAt) }, { key: 'business', label: '사업', children: businessId }, { key: 'scope', label: 'scope', children: detail.org }, { key: 'target', label: '대상 업무 / 과정', children: `${detail.targetType} / ${detail.targetId} · 과정 정보 미기록` }, { key: 'source', label: '출처', children: detail.source }, { key: 'reason', label: '사유', children: detail.reason }, { key: 'related', label: '연관 기록', children: detail.related ?? '미기록' },
      ]} /> <h4>변경 전 → 후</h4>{detail.changes.length ? detail.changes.map(c => <p key={c.field}>{c.field}: {c.before} → {c.after}</p>) : <p>변경 전후 값 미기록</p>}</>}
    </Card></div>}
  </div>;
}
