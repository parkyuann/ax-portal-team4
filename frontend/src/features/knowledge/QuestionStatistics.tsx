import { useState, type ReactNode } from 'react';
import dayjs from 'dayjs';
import { Button, Progress, Table } from 'antd';
import { CalendarRangePicker, FeedbackState } from '../../shared/design-system/index.ts';
import { request } from '../../shared/api/http.ts';
import { queryString } from '../../shared/api/page.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';
import { framedTable, knowledgeControls, knowledgePanel, knowledgeTable } from './knowledgeUi.ts';

// F34 GET /admin/question-statistics. 시안(관리자/챗봇질문통계)의 조직·영역·과정 필터, 의도별 답 없음,
// 답 없음 유형, 주별 답 없음은 응답에 없어 표시하지 않는다.
type IntentCount = { intentId: string; name: string; questions: number };
type UnansweredCount = { question: string; questions: number };
type Statistics = {
  questions: number;
  unanswered: number;
  candidatesShown: number;
  candidatesSelected: number;
  frequentIntents: IntentCount[];
  frequentUnanswered: UnansweredCount[];
};

const number = new Intl.NumberFormat('ko-KR');
const percent = new Intl.NumberFormat('ko-KR', {
  style: 'percent',
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
});
const ratio = (part: number, total: number) => (total > 0 ? percent.format(part / total) : '—');
const emptyPeriod = { from: '', to: '' };

export function QuestionStatistics({ businessId }: { businessId: string }) {
  const [draft, setDraft] = useState(emptyPeriod);
  const [period, setPeriod] = useState(emptyPeriod);
  const stats = useAsyncLoad(
    (signal) => request<Statistics>('/admin/question-statistics?' + queryString({ businessId, ...period }), { signal }),
    [businessId, period.from, period.to],
  );
  const data = stats.data;
  const periodLabel = period.from || period.to ? '선택 기간' : '전체 기간';

  return (
    <section aria-labelledby="question-statistics-title" className={'grid min-w-0 gap-5 ' + knowledgeControls}>
      <header>
        <h1 id="question-statistics-title" className="m-0 text-[28px] leading-10 font-bold">
          챗봇 질문 통계
        </h1>
        <p className="mb-0 mt-1 text-xs text-(--ds-secondary)">
          질문 의도와 답 없음 현황을 집계 데이터로만 확인합니다.
        </p>
      </header>
      <div className="flex flex-wrap items-center gap-3 [&_.ant-btn]:min-h-10 [&_.ant-picker]:min-h-10">
        <CalendarRangePicker
          className="w-full sm:w-60 [&_input]:text-xs!"
          aria-label="통계 기간 (한국 시간)"
          placeholder={['시작일', '종료일']}
          allowEmpty={[true, true]}
          value={[draft.from ? dayjs(draft.from) : null, draft.to ? dayjs(draft.to) : null]}
          onChange={(dates) =>
            setDraft({ from: dates?.[0]?.format('YYYY-MM-DD') ?? '', to: dates?.[1]?.format('YYYY-MM-DD') ?? '' })
          }
        />
        <Button
          color="primary"
          variant="outlined"
          onClick={() => {
            if (draft.from === period.from && draft.to === period.to) stats.retry();
            else setPeriod(draft);
          }}
        >
          조회하기
        </Button>
        {(draft.from || draft.to || period.from || period.to) && (
          <Button
            type="text"
            onClick={() => {
              setDraft(emptyPeriod);
              setPeriod(emptyPeriod);
            }}
          >
            기간 초기화
          </Button>
        )}
      </div>
      <p className="m-0 flex items-start gap-2 rounded-md bg-(--ds-brandTintOnPage) p-3.5 text-xs">
        <span aria-hidden="true" className="text-(--ds-brand)">
          ⓘ
        </span>
        <span>
          사용자별 질문 기록은 표시하지 않습니다. 개인정보가 감지된 부분은 가린 문장으로만 집계하며, 기간은 한국 시간
          기준입니다.
        </span>
      </p>
      {!data ? (
        <AsyncLoadState {...stats} />
      ) : data.questions === 0 ? (
        <FeedbackState state="empty" title="해당 기간의 질문 기록이 없습니다." />
      ) : (
        <>
          <div className="grid grid-cols-2 gap-4 max-sm:gap-2 lg:grid-cols-4">
            <Metric label="집계 질문" value={number.format(data.questions)} note={periodLabel} />
            <Metric
              label="응답 있음"
              value={number.format(data.questions - data.unanswered)}
              note={ratio(data.questions - data.unanswered, data.questions)}
            />
            <Metric
              label="답 없음"
              value={number.format(data.unanswered)}
              note={ratio(data.unanswered, data.questions)}
              accent
            />
            <Metric
              label="후보 선택률"
              value={ratio(data.candidatesSelected, data.candidatesShown)}
              note={`${number.format(data.candidatesSelected)} / ${number.format(data.candidatesShown)}건`}
            />
          </div>
          <div className="grid min-w-0 items-start gap-5 min-[1200px]:grid-cols-[minmax(0,1fr)_340px]">
            <Panel title="TOP 10 질문 의도" extra="질문 건수 내림차순">
              <Table<IntentCount & { rank: number }>
                className={knowledgeTable + ' ' + framedTable}
                size="middle"
                rowKey="intentId"
                pagination={false}
                scroll={{ x: 420 }}
                locale={{ emptyText: '집계할 의도가 없습니다.' }}
                dataSource={data.frequentIntents.map((row, index) => ({ ...row, rank: index + 1 }))}
                columns={[
                  { title: '순위', dataIndex: 'rank', width: 72, className: 'font-semibold tabular-nums' },
                  { title: '의도', dataIndex: 'name' },
                  {
                    title: '질문',
                    dataIndex: 'questions',
                    width: 110,
                    className: 'tabular-nums',
                    render: (value: number) => number.format(value),
                  },
                  {
                    title: '비중',
                    width: 110,
                    className: 'tabular-nums',
                    render: (_, row) => ratio(row.questions, data.questions),
                  },
                ]}
              />
              <p className="mb-0 mt-5 text-xs text-(--ds-secondary)">
                바로 응답했거나 사용자가 후보에서 고른 의도를 집계합니다. 비중은 집계 질문 대비입니다.
              </p>
            </Panel>
            <Panel title="답 없음이 많은 질문" extra={`${number.format(data.unanswered)}건`}>
              <p className="mb-4 mt-0 text-xs text-(--ds-secondary)">
                답을 찾지 못했거나 사용자가 답 없음으로 표시한 질문 · 상위 10개
              </p>
              {data.frequentUnanswered.length ? (
                <ol className="m-0 grid list-none gap-4 p-0">
                  {data.frequentUnanswered.map((row) => (
                    <li key={row.question} className="grid gap-1.5">
                      <div className="flex items-start justify-between gap-3 text-[13px]">
                        <span className="min-w-0 [overflow-wrap:anywhere]">{row.question}</span>
                        <strong className="shrink-0 tabular-nums">{number.format(row.questions)}건</strong>
                      </div>
                      <Progress
                        aria-label={row.question}
                        percent={data.unanswered ? (row.questions / data.unanswered) * 100 : 0}
                        showInfo={false}
                        size={{ height: 10 }}
                        strokeColor="var(--ds-brand)"
                        railColor="var(--ds-track)"
                      />
                    </li>
                  ))}
                </ol>
              ) : (
                <p className="m-0 text-[13px] text-(--ds-secondary)">답 없음 기록이 없습니다.</p>
              )}
            </Panel>
          </div>
        </>
      )}
    </section>
  );
}

function Metric({ label, value, note, accent }: { label: string; value: string; note: string; accent?: boolean }) {
  return (
    <div className={knowledgePanel + ' px-4 py-4 max-sm:px-3 max-sm:py-3'}>
      <p className="m-0 text-xs text-(--ds-secondary)">{label}</p>
      <div className="mt-2 flex flex-wrap items-baseline justify-between gap-1">
        <strong className={'text-[28px] leading-9 tabular-nums max-sm:text-xl ' + (accent ? 'text-(--ds-brand)' : '')}>
          {value}
        </strong>
        <span className="text-[11px] text-(--ds-secondary) tabular-nums">{note}</span>
      </div>
    </div>
  );
}

function Panel({ title, extra, children }: { title: string; extra: string; children: ReactNode }) {
  return (
    <section className={knowledgePanel + ' p-5 sm:p-8'} aria-label={title}>
      <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="m-0 text-lg leading-7 font-bold">{title}</h2>
        <span className="text-xs text-(--ds-secondary)">{extra}</span>
      </div>
      {children}
    </section>
  );
}
