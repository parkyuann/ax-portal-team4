import dayjs from 'dayjs';
import infoIcon from './csv-import-assets/info.svg';
import { useState } from 'react';
import { Button, Card, Drawer, Progress, Select, Table } from 'antd';
import { CalendarRangePicker, FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { emptyQuestionFilter, filterQuestions, intentStatistics, noAnswerTypes, questionCounts, questionExamples, questionRatio, weeklyStatistics } from './questionStatistics.ts';
import { reportCard, reportTable } from './ReportLayout.tsx';
const statisticsCard = 'grid min-w-0 grid-cols-1 gap-5 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-6 max-sm:p-4';
const statisticsTitle = 'm-0 text-xl leading-7.5 font-extrabold';
const statisticsCaption = 'm-0 text-xs leading-4.5 text-(--ds-secondary)';
const themedControl = 'bg-(--ds-workspaceSurface)! text-(--ds-text)!';

function Ratio({ numerator, denominator }: { numerator: number; denominator: number }) {
  const breakdown = questionRatio(numerator, denominator);
  return <span title={breakdown}>{denominator ? breakdown.split(' ')[0] : breakdown}</span>;
}

export function QuestionStatisticsPreview({ businessId }: { businessId: string }) {
  const { scenario, retry } = usePreviewLoadState('statisticsState');
  const [draft, setDraft] = useState(emptyQuestionFilter), [filter, setFilter] = useState(emptyQuestionFilter);
  const [selected, setSelected] = useState<string>();
  const all = scenario === 'empty' ? [] : questionExamples(businessId);
  const rows = filterQuestions(all, businessId, filter), counts = questionCounts(rows);
  const intents = intentStatistics(rows), weeks = weeklyStatistics(rows), detail = intents.find(r => r.intent === selected);
  const peakNoAnswer = Math.max(1, ...weeks.map(week => week.noAnswer));
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  return <div className="grid min-w-0 gap-5">
    <header><h1 className="m-0 text-[28px] leading-10 font-bold">챗봇 질문 통계 <span className="ml-2 rounded bg-(--ds-brandTintOnSurface) px-2 py-1 align-middle text-sm text-(--ds-text)">예시</span></h1><p className="mt-1 text-[13px] text-(--ds-secondary)">화면 확인용 예시 데이터입니다.</p></header>
    <div className="flex flex-wrap items-center gap-4 [&_.ant-btn]:h-10.5! [&_.ant-picker]:h-10.5! [&_.ant-select]:h-10.5!">
      <CalendarRangePicker aria-label="통계 기간 (KST)" placeholder={['통계 시작일', '통계 종료일']}
        className={`w-56 max-w-full ${themedControl} [&_input]:text-(--ds-text)!`} allowEmpty={[true, true]}
        value={[draft.from ? dayjs(draft.from) : null, draft.to ? dayjs(draft.to) : null]}
        onChange={dates => setDraft(previous => ({
          ...previous, from: dates?.[0]?.format('YYYY-MM-DD') ?? '', to: dates?.[1]?.format('YYYY-MM-DD') ?? '',
        }))} />
      {(['org', 'area', 'intent'] as const).map((key, i) => <Select key={key} aria-label={['통계 조직', '통계 영역', '통계 분류'][i]} className={`min-w-27 ${themedControl} [&_.ant-select-selector]:bg-(--ds-workspaceSurface)! [&_.ant-select-content]:text-(--ds-text)! [&_.ant-select-selection-item]:text-(--ds-text)!`} value={draft[key]} onChange={value => setDraft({ ...draft, [key]: value })} options={[{ value: '', label: ['조직 전체', '영역 전체', '분류 전체'][i] }, ...[...new Set(all.map(r => key === 'intent' ? r.intent ?? '미분류' : r[key]))].sort().map(value => ({ value, label: value }))]} />)}
      <Button type="primary" className={`${themedControl} border-(--ds-border)!`} disabled={invalid} onClick={() => { setFilter({ ...draft }); setSelected(undefined); }}>조회하기</Button>
      {(Object.values(draft).some(Boolean) || Object.values(filter).some(Boolean)) && <Button className={themedControl} onClick={() => { setDraft(emptyQuestionFilter); setFilter(emptyQuestionFilter); setSelected(undefined); }}>초기화</Button>}
    </div>{invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
    <p className="m-0 flex items-center gap-2.5 rounded-md bg-(--ds-brandTintOnPage) p-3.5 text-xs"><img src={infoIcon} alt="" className="shrink-0" />개인정보·질문 원문·사용자별 로그는 노출하지 않습니다. 아래 의도명은 통계용 분류이며 실제 질문 내용이 아닙니다.</p>
    {scenario === 'loading' || scenario === 'error' ? <FeedbackState state={scenario} onRetry={retry} /> : <>
      <section className="grid grid-cols-4 gap-4 max-sm:gap-2 max-sm:[&_.ant-card-body]:p-2!" aria-label="질문 집계">
        {[
          ['집계 질문', counts.total, '선택 기간'], ['응답 있음', counts.answered, questionRatio(counts.answered, counts.total)],
          ['답 없음', counts.noAnswer, questionRatio(counts.noAnswer, counts.total)], ['의도 분류', counts.intents, 'TOP 10'],
        ].map(([label, value, note]) => <Card key={label} className={reportCard + " [&_.ant-card-body]:px-5! [&_.ant-card-body]:py-3!"}>
          <span className="break-keep text-xs text-(--ds-secondary) max-sm:text-[11px]">{label}</span>
          <div className="mt-2 flex flex-wrap items-baseline justify-between gap-2"><strong className={'text-[32px] tabular-nums leading-10 max-sm:text-xl ' + (label === '답 없음' ? 'text-(--ds-brand)' : '')}>{value}</strong><span className="text-xs text-(--ds-secondary) max-sm:sr-only">{note}</span></div>
        </Card>)}
      </section>
      {!rows.length ? <FeedbackState state="empty" title={all.length ? '필터 결과가 없습니다.' : '집계할 질문 통계가 없습니다.'} onRetry={retry} /> : <>
        <div className="grid min-w-0 grid-cols-1 items-start gap-5 2xl:grid-cols-[minmax(0,1fr)_340px]">
          <section aria-labelledby="question-ranking" className={statisticsCard}>
            <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
              <h2 id="question-ranking" className={statisticsTitle}>TOP 10 질문 의도</h2>
              <span className={statisticsCaption}>질문 건수 내림차순</span>
            </div>
            <Table className={reportTable + ' [&_.ant-table-container]:overflow-hidden [&_.ant-table-container]:rounded-lg! [&_.ant-table-container]:border [&_.ant-table-container]:border-solid [&_.ant-table-container]:border-(--ds-border) [&_.ant-table-cell]:px-2! xl:[&_.ant-table-cell]:px-6! [&_.ant-table-thead_th]:h-10.5 [&_.ant-table-thead_th]:py-0! [&_.ant-table-thead_th]:before:hidden [&_.ant-table-tbody_td]:h-13.75 [&_.ant-table-tbody_td]:py-0! [&_.ant-table-tbody_td]:text-(--ds-text)! [&_.ant-table-tbody_tr:last-child_td]:border-b-0!'}
              size="small" rowKey="intent" dataSource={intents.slice(0, 10)} pagination={false} scroll={{ x: 520 }} columns={[
                { title: '순위', width: 48, align: 'center', render: (_, _row, index) => <strong>{index + 1}</strong> },
                { title: '통계용 의도 분류', width: '22%', render: (_, row) => <Button type="link" className="h-auto! whitespace-normal p-0! text-left text-[13px]! font-normal! text-(--ds-text)! hover:underline" onClick={() => setSelected(row.intent)}>{row.intent}</Button> },
                { title: '질문', dataIndex: 'total' },
                { title: '비중', render: (_, row) => <Ratio numerator={row.total} denominator={counts.total} /> },
                { title: '답 없음', dataIndex: 'noAnswer' },
                { title: '답 없음률', render: (_, row) => <Ratio numerator={row.noAnswer} denominator={row.total} /> },
              ]} />
            <p className={statisticsCaption}>개별 사용자나 질문 원문은 표시하지 않습니다.</p>
          </section>
          <div className="grid min-w-0 gap-5 sm:max-2xl:grid-cols-2">
            <section aria-labelledby="no-answer-summary" className={statisticsCard}>
              <div className="flex items-center justify-between gap-3">
                <h2 id="no-answer-summary" className={statisticsTitle}>답 없음 요약</h2>
                <span className={statisticsCaption}>{counts.noAnswer}건</span>
              </div>
              <p className={statisticsCaption}>집계된 답 없음 유형</p>
              {noAnswerTypes(rows).map(row => <div className="grid gap-2" key={row.label}>
                <div className="flex justify-between gap-2 text-[13px] leading-5"><span>{row.label}</span><strong className="shrink-0 font-bold">{row.count}건</strong></div>
                <Progress className="block! leading-none!" percent={counts.noAnswer ? row.count / counts.noAnswer * 100 : 0} showInfo={false} size={['100%', 16]} trailColor="var(--ds-subtle)" strokeColor="var(--ds-brand)" />
              </div>)}
            </section>
            <section aria-labelledby="weekly-no-answer" className={statisticsCard}>
              <h2 id="weekly-no-answer" className={statisticsTitle}>주별 답 없음</h2>
              <div className="flex min-h-37.5 flex-wrap items-end justify-center gap-x-5.5 gap-y-3">
                {weeks.map((row, index) => <div className="flex w-10 flex-col items-center gap-2 text-xs leading-4.5" key={row.week} aria-label={row.week + ' 답 없음 ' + row.noAnswer + '건'}>
                  <div className="grid justify-items-center gap-1">
                    <strong>{row.noAnswer}</strong>
                    <span className="w-10 rounded-t bg-(--ds-brand)" style={{ height: row.noAnswer / peakNoAnswer * 90 }} />
                  </div>
                  <span title={row.week} className="text-(--ds-secondary)">{index + 1}주</span>
                </div>)}
              </div>
              <p className={statisticsCaption}>주별 질문 중 답 없음 건수</p>
            </section>
          </div>
        </div>
      </>}
    </>}
    <Drawer title="선택 분류 집계" open={!!selected} onClose={() => setSelected(undefined)}>{detail && <><h3>{detail.intent}</h3><p>질문 {detail.total}건 · 응답 있음 {detail.answered}건 · 답 없음 {detail.noAnswer}건</p><p>비중 {questionRatio(detail.total, counts.total)}</p><p>답 없음률 {questionRatio(detail.noAnswer, detail.total)}</p><p>후보 선택률 {questionRatio(detail.selected, detail.presented)}</p><p>현재 적용한 기간·조직·영역·분류의 집계입니다.</p></>}</Drawer>
  </div>;
}
