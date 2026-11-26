import { useState } from 'react';
import { Alert, Button, Card, Drawer, Progress, Select, Table, Tabs } from 'antd';
import dayjs from 'dayjs';
import { CalendarRangePicker } from '../../../shared/design-system/index.ts';
import downloadIcon from './assets/download.svg';
import { ReportLayout, reportCard, reportTable } from './ReportLayout.tsx';
import { FeedbackState, StatusTag } from '../../../shared/design-system/index.ts';
import { isCompleted } from '../../tasks/taskStatus.ts';
import { readPreviewCourses } from '../../courses/preview/coursePreviewStore.ts';
import { usePreviewLoadState } from '../../courses/preview/usePreviewLoadState.ts';
import {
  emptyReportFilter,
  filterReport,
  isOverdue,
  kstDate,
  reportCounts,
  reportCsv,
  reportRows,
  reviewLabel,
  type ReportFilter,
  type ReportRow,
} from './complianceReport.ts';

const panel =
  reportCard +
  ' [&_.ant-card-head]:px-4! [&_.ant-card-body]:px-4! [&_.ant-card-body]:pt-2! [&_.ant-card-body]:pb-4! sm:[&_.ant-card-head]:px-6! sm:[&_.ant-card-body]:px-6! sm:[&_.ant-card-body]:pb-6!';
const table =
  reportTable +
  ' [&_.ant-table-container]:overflow-hidden [&_.ant-table-container]:rounded-lg [&_.ant-table-container]:border [&_.ant-table-container]:border-(--ds-border) [&_.ant-table-cell]:px-3! [&_.ant-table-cell]:py-2.5! [&_.ant-table-cell::before]:hidden! [&_.ant-pagination]:m-0! [&_.ant-pagination]:mt-4! [&_.ant-pagination]:justify-center!';

export function ComplianceReport({
  businessId,
  onNavigate,
}: {
  businessId: string;
  onNavigate?: (menu: string) => void;
}) {
  const { scenario, retry } = usePreviewLoadState('listState');
  const [filter, setFilter] = useState<ReportFilter>(emptyReportFilter);
  const [draft, setDraft] = useState(filter);
  const [tab, setTab] = useState('incomplete');
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<ReportRow>();
  const [at, setAt] = useState(() => new Date());
  let all: ReportRow[] = [],
    failed = false;
  try {
    if (scenario === 'ready') all = reportRows(readPreviewCourses(sessionStorage), businessId);
  } catch {
    failed = true;
  }
  const day = kstDate(at);
  const timestamp = at.toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', hour12: false }) + ' KST';
  const scope = `${businessId === 'business-1' ? '사업 1' : '사업 2'} · 해당 사업 전체 조직/영역 (관리자 목업)`;
  const rows = filterReport(all, filter),
    counts = reportCounts(rows, day);
  const detail = rows
    .filter((r) => (tab === 'overdue' ? isOverdue(r, day) : !isCompleted(r)))
    .sort((a, b) => (a.dueDate ?? '9999').localeCompare(b.dueDate ?? '9999') || a.key.localeCompare(b.key));
  const options = (key: 'org' | 'area' | 'assigneeName') =>
    [...new Set(all.map((r) => r[key] ?? '미배정'))].map((value) => ({ value, label: value }));
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  function download() {
    const url = URL.createObjectURL(
      new Blob([reportCsv(rows, filter, timestamp, scope)], { type: 'text/csv;charset=utf-8' }),
    );
    const link = document.createElement('a');
    link.href = url;
    link.download = `compliance-${day}.csv`;
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  const groups = [...new Set(rows.map((row) => JSON.stringify([row.org, row.area])))].map((key) => {
    const [org, area] = JSON.parse(key) as string[];
    return {
      key,
      org,
      area,
      ...reportCounts(
        rows.filter((row) => row.org === org && row.area === area),
        day,
      ),
    };
  });
  const columns = [
    {
      title: '업무 / 과정',
      render: (_: unknown, r: ReportRow) => (
        <button
          type="button"
          className="border-0 bg-transparent p-0 text-left text-(--ds-text) hover:underline"
          onClick={() => setSelected(r)}
        >
          <strong>{r.title}</strong>
          <span className="block text-xs text-(--ds-secondary)">{r.course}</span>
        </button>
      ),
    },
    {
      title: '조직 / 영역',
      render: (_: unknown, r: ReportRow) => (
        <>
          {r.org}
          <br />
          {r.area}
        </>
      ),
    },
    { title: '담당자', render: (_: unknown, r: ReportRow) => r.assigneeName ?? '미배정' },
    { title: '마감일 ↑', render: (_: unknown, r: ReportRow) => r.dueDate ?? '마감 없음' },
    {
      title: '상태',
      render: (_: unknown, r: ReportRow) => (
        <StatusTag tone={isOverdue(r, day) ? 'danger' : r.dueDate === day ? 'warning' : 'info'}>
          {isOverdue(r, day) ? '마감 지남' : r.dueDate === day ? '오늘 마감' : '미완료'}
        </StatusTag>
      ),
    },
  ];
  return (
    <ReportLayout
      active="compliance"
      onNavigate={onNavigate}
      title="이행 현황 리포트"
      description="기간과 조직·영역별 업무 진행 및 미완료 현황을 확인합니다."
      action={
        <Button
          type="primary"
          icon={<img src={downloadIcon} alt="" />}
          onClick={download}
          disabled={scenario !== 'ready' || failed || !rows.length}
        >
          CSV 다운로드
        </Button>
      }
    >
      {/* 이행 현황 집계 API가 아직 없어 브라우저에 저장된 예시 과정으로 계산한다. API가 생기면 이 안내와 예시 저장소 연결을 함께 걷어낸다. */}
      <Alert
        type="info"
        showIcon
        title="예시 데이터 표시 중"
        description="이행 현황 서버 API가 아직 없어 예시 과정 데이터로 집계한 화면입니다. 실제 운영 데이터와 다릅니다."
      />
      <div className="grid min-w-0 grid-cols-2 gap-2 sm:grid-cols-5 sm:items-center sm:gap-3 min-[900px]:flex min-[900px]:flex-wrap [&_.ant-btn]:min-h-10 [&_.ant-picker]:min-h-10 [&_.ant-select]:h-10">
        <CalendarRangePicker
          className="col-span-full w-full min-w-0 sm:w-60 [&_input]:text-xs!"
          aria-label="마감 기간"
          placeholder={['마감 시작일', '마감 종료일']}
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
        {(['org', 'area', 'course', 'assignee'] as const).map((key, i) => {
          const label = ['조직', '영역', '과정', '담당자'][i];
          return (
            <Select
              key={key}
              aria-label={label}
              className="min-w-0 min-[900px]:min-w-22"
              value={draft[key]}
              onChange={(value) => setDraft({ ...draft, [key]: value })}
              options={[
                { value: '', label: label + ' 전체' },
                ...(key === 'course'
                  ? [...new Map(all.map((row) => [row.courseId, { value: row.courseId, label: row.course }])).values()]
                  : options(key === 'assignee' ? 'assigneeName' : key)),
              ]}
            />
          );
        })}
        <Button
          type="primary"
          className="min-[900px]:ml-auto"
          disabled={invalid}
          onClick={() => {
            setFilter(draft);
            setPage(1);
            setAt(new Date());
          }}
        >
          조회하기
        </Button>
        {Object.values(draft).some(Boolean) && (
          <Button
            type="text"
            onClick={() => {
              setDraft(emptyReportFilter);
              setFilter(emptyReportFilter);
              setTab('incomplete');
              setPage(1);
            }}
          >
            필터 초기화
          </Button>
        )}
      </div>
      {invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
      {scenario === 'loading' || scenario === 'error' || failed ? (
        <FeedbackState
          state={failed ? 'error' : (scenario as 'loading' | 'error')}
          title={failed ? '저장된 과정 데이터를 읽지 못했습니다. 원본 데이터를 확인한 후 재시도하세요.' : undefined}
          onRetry={retry}
        />
      ) : !all.length ? (
        <FeedbackState state="empty" title="집계할 업무 데이터가 없습니다." />
      ) : !rows.length ? (
        <FeedbackState state="empty" title="조회 조건에 맞는 업무가 없습니다. 필터를 초기화해 주세요." />
      ) : (
        <>
          <section className="grid grid-cols-4 gap-4 max-sm:gap-2 [&_.ant-card-body]:p-4! max-sm:[&_.ant-card-body]:p-2!">
            {[
              { label: '전체 할 일', value: counts.total, note: '선택 기간', color: '' },
              { label: '완료', value: counts.done, note: counts.rate + '%', color: '' },
              { label: '미완료', value: counts.incomplete, note: '진행 중 포함', color: 'text-(--ds-link)' },
              { label: '기한 경과', value: counts.overdue, note: '미완료 중', color: 'text-(--ds-danger)' },
            ].map((item) => (
              <Card key={item.label} className={reportCard}>
                <p className="m-0 break-keep text-xs text-(--ds-secondary) max-sm:text-[11px]">{item.label}</p>
                <div className="mt-2 flex flex-wrap items-baseline justify-between gap-1">
                  <strong className={'text-[28px] tabular-nums max-sm:text-xl ' + item.color}>{item.value}</strong>
                  <span className="text-xs text-(--ds-secondary) max-sm:sr-only">{item.note}</span>
                </div>
              </Card>
            ))}
          </section>
          <div className="grid min-w-0 grid-cols-1 gap-5 min-[1100px]:grid-cols-2">
            <Card title="조직·영역별 진행" className={panel}>
              <div className="grid gap-3" aria-label="진행률">
                {groups.map((group) => (
                  <div key={group.key}>
                    <div className="flex flex-wrap justify-between gap-2 text-xs">
                      <strong>
                        {group.org} / {group.area}
                      </strong>
                      <span className="text-(--ds-secondary)">
                        {group.done} / {group.total}건 · {group.rate}%
                      </span>
                    </div>
                    <Progress
                      aria-label={group.org + ' / ' + group.area}
                      percent={group.rate}
                      showInfo={false}
                      strokeColor="var(--ds-brand)"
                    />
                  </div>
                ))}
              </div>
            </Card>
            <Card title="이행 현황 요약" className={panel}>
              <Table
                className={table + ' [&_.ant-table-cell]:px-2! [&_.ant-table-thead_th]:whitespace-nowrap'}
                size="small"
                rowKey="key"
                dataSource={groups}
                pagination={false}
                scroll={{ x: 240 }}
                columns={[
                  {
                    title: '조직·영역',
                    render: (_, group) => (
                      <strong>
                        {group.org} / {group.area}
                      </strong>
                    ),
                  },
                  { title: '완료', dataIndex: 'done' },
                  { title: '미완료', dataIndex: 'incomplete' },
                  { title: '기한 경과', dataIndex: 'overdue' },
                ]}
              />
            </Card>
          </div>
          <Card title="미완료 업무 상세" className={panel}>
            <Tabs
              className="[&_.ant-tabs-nav]:mb-3!"
              activeKey={tab}
              onChange={(v) => {
                setTab(v);
                setPage(1);
              }}
              items={[
                { key: 'incomplete', label: `전체 ${counts.incomplete}` },
                { key: 'overdue', label: `기한 경과 ${counts.overdue}` },
              ]}
            />
            <Table
              className={table}
              size="small"
              rowKey="key"
              dataSource={detail}
              columns={columns}
              scroll={{ x: 520 }}
              pagination={{ current: page, pageSize: 5, showSizeChanger: false, onChange: setPage }}
              locale={{ emptyText: '해당 미완료 업무가 없습니다.' }}
            />
          </Card>
        </>
      )}
      <Drawer open={!!selected} onClose={() => setSelected(undefined)} title="관련 과정 / 할 일 상세" size="large">
        {selected && (
          <>
            <h3>{selected.course}</h3>
            <p>
              {selected.org} · {selected.area}
            </p>
            <h4>{selected.title}</h4>
            <p>담당자: {selected.assigneeName ?? '미배정'}</p>
            <p>마감일: {selected.dueDate ?? '마감 없음'}</p>
            <p>
              업무 상태: {selected.status} · {reviewLabel(selected)}
            </p>
            <p>{selected.description}</p>
            <p>
              기준일: {selected.baseDate ?? '없음'} / 조정 전: {selected.rawDate ?? '없음'}
            </p>
            <p>{selected.shiftReason}</p>
            <Button onClick={() => setSelected(undefined)}>이행 목록으로 복귀 (필터·페이지 유지)</Button>
          </>
        )}
      </Drawer>
    </ReportLayout>
  );
}
