import { Alert, Card, Input, Select, Table } from 'antd';
import { useState } from 'react';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';

const statuses = {
  ONGOING: { label: '운영 중', tone: 'success' },
  UPCOMING: { label: '개강 예정', tone: 'neutral' },
  ENDED: { label: '종료', tone: 'info' },
} as const;

export interface CourseListRow {
  id: string;
  name: string;
  externalKey: string;
  orgUnitId: string;
  orgUnitName: string;
  startDate: string;
  endDate: string;
  assignees: string[];
  status: keyof typeof statuses;
  completedTasks: number;
  totalTasks: number;
}

export interface CourseListState {
  query: string;
  orgUnitId?: string;
  assignee?: string;
  year?: string;
  status?: CourseListRow['status'];
  page: number;
}

export function CourseList({ rows, state, onRetry, initialState, onListStateChange, detailHref }: {
  rows: CourseListRow[];
  state: 'ready' | 'loading' | 'error' | 'empty';
  onRetry: () => void;
  initialState: CourseListState;
  onListStateChange: (state: CourseListState) => void;
  detailHref: (id: string) => string;
}) {
  const [listState, setListState] = useState(initialState);
  const { query, orgUnitId, status, page, assignee, year } = listState;
  function update(next: Partial<CourseListState>) {
    const updated = { ...listState, page: 1, ...next };
    setListState(updated);
    onListStateChange(updated);
  }
  if (state !== 'ready') return <FeedbackState state={state} onRetry={onRetry}
    title={{ loading: '과정 목록을 불러오는 중입니다.', error: '과정 목록을 불러오지 못했습니다.', empty: '등록된 과정이 없습니다.' }[state]} />;

  const search = query.trim().toLowerCase();
  const filtered = rows.filter(row =>
    (!assignee || row.assignees.includes(assignee)) && (!year || row.startDate.startsWith(year + '-')) &&
    (!orgUnitId || row.orgUnitId === orgUnitId) && (!status || row.status === status) &&
    (row.name.toLowerCase().includes(search) || row.externalKey.toLowerCase().includes(search)));
  const organizations = [...new Map(rows.map(row => [row.orgUnitId, row.orgUnitName]))]
    .map(([value, label]) => ({ value, label }));
  const assignees = [...new Set(rows.flatMap(row => row.assignees))];
  const years = [...new Set(rows.map(row => row.startDate.slice(0, 4)))].sort().reverse();
  const counts = [
    { label: '전체 과정', detail: '전체 사업', value: rows.length },
    { label: '운영 중', detail: '교육 진행', value: rows.filter(row => row.status === 'ONGOING').length },
    { label: '개강 예정', detail: '시작일 기준', value: rows.filter(row => row.status === 'UPCOMING').length },
    { label: '담당자 미배정', detail: '배정 확인', value: rows.filter(row => !row.assignees.length).length },
  ];

  return <div className="grid gap-5">
    <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
      {counts.map(({ label, value, detail }) => <Card key={label} size="small">
        <div className="ds-muted">{label}</div>
        <div className="mt-2 flex items-end justify-between gap-2"><strong className="text-3xl">{value}</strong><span className="ds-muted text-xs">{detail}</span></div>
      </Card>)}
    </div>
    <Alert type="warning" showIcon title="과정 등록 시 선택한 템플릿으로 할 일이 자동 생성됩니다. CSV는 사전 검증 결과를 확인한 후 적용합니다." />
    <Card title="등록 과정" extra={<span className="ds-muted text-xs">전체 {rows.length}개</span>}>
      <div className="mb-4 flex flex-wrap gap-2">
        <Input className="max-w-xs" aria-label="과정명 또는 외부 키 검색" placeholder="과정명 또는 외부 키 검색"
          allowClear maxLength={200} value={query} onChange={event => update({ query: event.target.value })} />
        <Select className="min-w-28" aria-label="상태 필터" placeholder="전체 상태" allowClear value={status}
          options={Object.entries(statuses).map(([value, { label }]) => ({ value, label }))}
          onChange={value => update({ status: value })} />
        <Select className="min-w-32" aria-label="조직 필터" placeholder="전체 조직" allowClear value={orgUnitId}
          options={organizations} onChange={value => update({ orgUnitId: value })} />
        <Select className="min-w-32" aria-label="담당자 필터" placeholder="전체 담당자" allowClear value={assignee}
          options={assignees.map(value => ({ value, label: value }))} onChange={value => update({ assignee: value })} />
        <Select className="min-w-24" aria-label="시작 연도" placeholder="전체 연도" allowClear value={year}
          options={years.map(value => ({ value, label: value + "년" }))} onChange={value => update({ year: value })} />
      </div>
      <Table<CourseListRow> rowKey="id" bordered size="middle" scroll={{ x: 740 }} dataSource={filtered}
        locale={{ emptyText: rows.length ? '검색 조건에 맞는 과정이 없습니다.' : '등록된 과정이 없습니다.' }}
        pagination={{ current: Math.min(page, Math.max(1, Math.ceil(filtered.length / 6))), pageSize: 6, showSizeChanger: false, onChange: page => update({ page }),
          showTotal: (total, [start, end]) => `전체 ${total}건 중 ${start}–${end}건` }}
        columns={[
          { title: '과정명', render: (_, row) => <><strong>{row.name}</strong><div className="ds-muted">{row.orgUnitName}</div></> },
          { title: '기간', render: (_, row) => `${row.startDate} ~ ${row.endDate}` },
          { title: '외부키', dataIndex: 'externalKey' },
          { title: '배정 담당자', render: (_, row) => row.assignees.join(' · ') || '미배정' },
          { title: '상태', render: (_, row) => <StatusTag tone={statuses[row.status].tone} lightProgress={row.status === 'ONGOING'}>{statuses[row.status].label}</StatusTag> },
          { title: '완료 / 전체', render: (_, row) => `${row.completedTasks} / ${row.totalTasks}` },
          { title: '관리', render: (_, row) => <a href={detailHref(row.id)} aria-label={row.name + ' 상세'}>상세 ›</a> },
        ]} />
    </Card>
  </div>;
}
