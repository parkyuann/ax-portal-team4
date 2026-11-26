import { useState } from 'react';
import dayjs from 'dayjs';
import { Button, Card, Statistic, Table } from 'antd';
import { CalendarRangePicker, FeedbackState } from '../../shared/design-system/index.ts';
import { request } from '../../shared/api/http.ts';
import { queryString } from '../../shared/api/page.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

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

const percent = new Intl.NumberFormat('ko-KR', { style: 'percent', maximumFractionDigits: 1 });
const emptyPeriod = { from: '', to: '' };

export function QuestionStatistics({ businessId }: { businessId: string }) {
  const [period, setPeriod] = useState(emptyPeriod);
  const stats = useAsyncLoad(
    (signal) => request<Statistics>('/admin/question-statistics?' + queryString({ businessId, ...period }), { signal }),
    [businessId, period.from, period.to],
  );
  const data = stats.data;

  return (
    <section aria-labelledby="question-statistics-title" className="grid min-w-0 gap-4">
      <header>
        <h1 id="question-statistics-title" className="m-0 text-2xl font-bold">
          챗봇 질문 통계
        </h1>
      </header>
      <div className="flex flex-wrap items-center gap-2">
        <CalendarRangePicker
          aria-label="통계 기간 (한국 시간)"
          placeholder={['시작일', '종료일']}
          value={[period.from ? dayjs(period.from) : null, period.to ? dayjs(period.to) : null]}
          onChange={(dates) =>
            setPeriod({ from: dates?.[0]?.format('YYYY-MM-DD') ?? '', to: dates?.[1]?.format('YYYY-MM-DD') ?? '' })
          }
        />
        <Button onClick={stats.retry}>새로고침</Button>
      </div>
      {!data ? (
        <AsyncLoadState {...stats} />
      ) : data.questions === 0 ? (
        <FeedbackState state="empty" title="해당 기간의 질문 기록이 없습니다." />
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-3">
            <Card size="small">
              <Statistic title="전체 질문" value={data.questions} suffix="건" />
            </Card>
            <Card size="small">
              <Statistic title="답 없음" value={data.unanswered} suffix="건" />
            </Card>
            <Card size="small">
              <Statistic
                title="후보 선택률"
                value={data.candidatesShown > 0 ? percent.format(data.candidatesSelected / data.candidatesShown) : '—'}
              />
              <p className="m-0 text-sm">
                {data.candidatesSelected}건 선택 · {data.candidatesShown}건 표시
              </p>
            </Card>
          </div>
          <Card title="자주 묻는 의도">
            <p className="mt-0 text-sm">바로 응답하거나 사용자가 후보를 선택한 질문을 집계합니다.</p>
            <Table<IntentCount>
              size="small"
              rowKey="intentId"
              pagination={false}
              locale={{ emptyText: '집계할 의도가 없습니다.' }}
              dataSource={data.frequentIntents}
              columns={[
                { title: '의도', dataIndex: 'name' },
                { title: '질문 수', dataIndex: 'questions', width: 100 },
              ]}
            />
          </Card>
          <Card title="답 없음이 많은 질문">
            <p className="mt-0 text-sm">자동 답 없음과 답 없음으로 기록된 질문을 한 건씩 셉니다.</p>
            <Table<UnansweredCount>
              size="small"
              pagination={false}
              locale={{ emptyText: '답 없음 기록이 없습니다.' }}
              dataSource={data.frequentUnanswered}
              rowKey={(row) => row.question}
              columns={[
                { title: '질문', dataIndex: 'question' },
                { title: '질문 수', dataIndex: 'questions', width: 100 },
              ]}
            />
          </Card>
        </>
      )}
    </section>
  );
}
