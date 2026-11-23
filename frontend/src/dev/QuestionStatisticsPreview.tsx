import { useState } from 'react';
import { Button, Card, Drawer, Input, Progress, Select, Table } from 'antd';
import { FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { emptyQuestionFilter, filterQuestions, intentStatistics, noAnswerTypes, questionCounts, questionExamples, questionRatio, weeklyStatistics } from './questionStatistics.ts';
import { reportCard, reportTable } from './ReportLayout.tsx';
export function QuestionStatisticsPreview({ businessId }: { businessId: string }) {
  const { scenario, retry } = usePreviewLoadState('statisticsState');
  const [draft, setDraft] = useState(emptyQuestionFilter), [filter, setFilter] = useState(emptyQuestionFilter);
  const [selected, setSelected] = useState<string>();
  const all = scenario === 'empty' ? [] : questionExamples(businessId);
  const rows = filterQuestions(all, businessId, filter), counts = questionCounts(rows);
  const intents = intentStatistics(rows), weeks = weeklyStatistics(rows), detail = intents.find(r => r.intent === selected);
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  return <div className="grid min-w-0 gap-5">
    <header><h1 className="m-0 text-[28px] leading-10 font-bold">챗봇 질문 통계</h1><p className="mt-1 text-xs text-(--ds-secondary)">질문 의도와 답 없음 현황을 집계 데이터로 확인합니다.</p></header>
    <div className="flex flex-wrap items-end gap-3">
      {(['from', 'to'] as const).map((key, i) => <label key={key}>{i ? '종료일' : '시작일'} (KST)<Input type="date" aria-label={i ? '통계 종료일' : '통계 시작일'} value={draft[key]} onChange={e => setDraft({ ...draft, [key]: e.target.value })} /></label>)}
      {(['org', 'area', 'intent'] as const).map((key, i) => <Select key={key} aria-label={['통계 조직', '통계 영역', '통계 분류'][i]} style={{ minWidth: 150 }} value={draft[key]} onChange={value => setDraft({ ...draft, [key]: value })} options={[{ value: '', label: ['전체 조직', '전체 영역', '전체 분류'][i] }, ...[...new Set(all.map(r => key === 'intent' ? r.intent ?? '미분류' : r[key]))].sort().map(value => ({ value, label: value }))]} />)}
      <Button type="primary" disabled={invalid} onClick={() => { setFilter({ ...draft }); setSelected(undefined); }}>조회</Button><Button onClick={() => { setDraft(emptyQuestionFilter); setFilter(emptyQuestionFilter); setSelected(undefined); }}>초기화</Button>
    </div>{invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}
    <p className="m-0 rounded-md bg-(--ds-primaryBg) p-3 text-xs">개인정보·질문 원문·사용자별 로그는 표시하지 않습니다.</p>
    {scenario === 'loading' || scenario === 'error' ? <FeedbackState state={scenario} onRetry={retry} /> : <>
      <section className="grid grid-cols-2 gap-4 xl:grid-cols-4" aria-label="질문 집계">
        {[
          ['집계 질문', counts.total, '선택 기간'], ['응답 있음', counts.answered, questionRatio(counts.answered, counts.total)],
          ['답 없음', counts.noAnswer, questionRatio(counts.noAnswer, counts.total)], ['의도 분류', counts.intents, 'TOP 10'],
        ].map(([label, value, note]) => <Card key={label} className={reportCard}>
          <span className="text-xs text-(--ds-secondary)">{label}</span>
          <div className="mt-2 flex flex-wrap items-baseline justify-between gap-2"><strong className={'text-[28px] ' + (label === '답 없음' ? 'text-(--ds-brand)' : '')}>{value}</strong><span className="text-xs text-(--ds-secondary)">{note}</span></div>
        </Card>)}
      </section>
      {!rows.length ? <FeedbackState state="empty" title={all.length ? '필터 결과가 없습니다.' : '집계할 질문 통계가 없습니다.'} onRetry={retry} /> : <>
        <div className="grid min-w-0 items-start gap-5 xl:grid-cols-[minmax(0,3fr)_minmax(230px,1fr)]"><Card title="TOP 10 질문 의도" extra="질문 건수 내림차순" className={reportCard}><Table className={reportTable} size="small" rowKey="intent" dataSource={intents.slice(0, 10)} pagination={false} scroll={{ x: 800 }} columns={[
          { title: '순위', render: (_, _row, index) => index + 1 }, { title: '통계용 의도 분류', render: (_, r) => <Button type="link" onClick={() => setSelected(r.intent)}>{r.intent}</Button> }, { title: '질문 수', dataIndex: 'total' }, { title: '비중', render: (_, r) => questionRatio(r.total, counts.total) }, { title: '답 없음', dataIndex: 'noAnswer' }, { title: '답 없음률', render: (_, r) => questionRatio(r.noAnswer, r.total) },
        ]} /></Card>
        <div className="grid gap-5">
          <Card title="답 없음 유형 요약" className={reportCard}>
            <div className="grid gap-3">{noAnswerTypes(rows).map(row => <div key={row.label}>
              <div className="flex justify-between gap-2 text-xs"><span>{row.label}</span><strong>{row.count}건</strong></div>
              <Progress percent={counts.noAnswer ? row.count / counts.noAnswer * 100 : 0} showInfo={false} strokeColor="var(--ds-brand)" />
            </div>)}</div>
          </Card>
          <Card title="주별 질문 · 답 없음" className={reportCard}>
            <div className="flex min-h-32 flex-wrap items-end justify-center gap-3">
              {weeks.map((row, index) => <div className="flex w-10 flex-col items-center gap-1 text-xs" key={row.week} aria-label={row.week + ' 답 없음 ' + row.noAnswer + '건'}>
                <strong>{row.noAnswer}</strong>
                <span className="w-8 rounded-t bg-(--ds-brand)" style={{ height: row.noAnswer / Math.max(...weeks.map(week => week.noAnswer), 1) * 90 }} />
                <span title={row.week} className="text-(--ds-secondary)">{index + 1}주</span>
              </div>)}
            </div>
          </Card>
        </div>
        </div>
      </>}
    </>}
    <Drawer title="선택 분류 집계" open={!!selected} onClose={() => setSelected(undefined)}>{detail && <><h3>{detail.intent}</h3><p>질문 {detail.total}건 · 응답 있음 {detail.answered}건 · 답 없음 {detail.noAnswer}건</p><p>비중 {questionRatio(detail.total, counts.total)}</p><p>답 없음률 {questionRatio(detail.noAnswer, detail.total)}</p><p>후보 선택률 {questionRatio(detail.selected, detail.presented)}</p><p>현재 적용한 기간·조직·영역·분류의 집계입니다.</p></>}</Drawer>
  </div>;
}
