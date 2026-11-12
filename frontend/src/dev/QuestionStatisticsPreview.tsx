import { useState } from 'react';
import { Alert, Button, Card, Drawer, Input, Select, Space, Table, Tabs, Tag } from 'antd';
import { FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { emptyQuestionFilter, filterQuestions, intentStatistics, noAnswerTypes, questionCounts, questionExamples, questionRatio, weeklyStatistics } from './questionStatistics.ts';
import './question-statistics.css';
export function QuestionStatisticsPreview({ businessId, onNavigate }: { businessId: string; onNavigate: (menu: string) => void }) {
  const { scenario, retry } = usePreviewLoadState('statisticsState');
  const [draft, setDraft] = useState(emptyQuestionFilter), [filter, setFilter] = useState(emptyQuestionFilter);
  const [selected, setSelected] = useState<string>();
  const all = scenario === 'empty' ? [] : questionExamples(businessId);
  const rows = filterQuestions(all, businessId, filter), counts = questionCounts(rows);
  const intents = intentStatistics(rows), weeks = weeklyStatistics(rows), detail = intents.find(r => r.intent === selected);
  const invalid = !!draft.from && !!draft.to && draft.from > draft.to;
  return <div className="admin-home question-statistics">
    <Tabs activeKey="statistics" onChange={onNavigate} items={[{ key: 'compliance', label: '이행 현황' }, { key: 'audit', label: '감사 로그' }, { key: 'statistics', label: 'AI 질문 통계' }]} />
    <Alert type="info" showIcon title={<><Tag>F34 권장 · OP02</Tag>원문·개인정보·사용자별 로그 없는 집계 전용 목업</>} description="KST 날짜 양끝 포함 · 주차는 KST 월요일 시작. 응답 있음은 전체에서 답 없음을 제외한 질문입니다. 미분류는 의도 분류 수에서 제외합니다." />
    <Card title="조회 조건"><Space wrap align="end">
      {(['from', 'to'] as const).map((key, i) => <label key={key}>{i ? '종료일' : '시작일'} (KST)<Input type="date" aria-label={i ? '통계 종료일' : '통계 시작일'} value={draft[key]} onChange={e => setDraft({ ...draft, [key]: e.target.value })} /></label>)}
      {(['org', 'area', 'intent'] as const).map((key, i) => <Select key={key} aria-label={['통계 조직', '통계 영역', '통계 분류'][i]} style={{ minWidth: 150 }} value={draft[key]} onChange={value => setDraft({ ...draft, [key]: value })} options={[{ value: '', label: ['전체 조직', '전체 영역', '전체 분류'][i] }, ...[...new Set(all.map(r => key === 'intent' ? r.intent ?? '미분류' : r[key]))].sort().map(value => ({ value, label: value }))]} />)}
      <Button type="primary" disabled={invalid} onClick={() => { setFilter({ ...draft }); setSelected(undefined); }}>조회</Button><Button onClick={() => { setDraft(emptyQuestionFilter); setFilter(emptyQuestionFilter); setSelected(undefined); }}>초기화</Button>
    </Space>{invalid && <p role="alert">종료일은 시작일 이후여야 합니다.</p>}</Card>
    {scenario === 'loading' || scenario === 'error' ? <FeedbackState state={scenario} onRetry={retry} /> : <>
      <section className="question-metrics" aria-label="질문 집계">{[['집계 질문', counts.total], ['응답 있음', counts.answered], ['답 없음', counts.noAnswer], ['의도 분류', counts.intents], ['후보 선택률', questionRatio(counts.selected, counts.presented)]].map(([label, value]) => <Card key={label}><span>{label}</span><strong>{value}</strong></Card>)}</section>
      <Alert type="info" title="목업 후보 선택률 = 후보 선택 완료 고유 질문 / 후보 제시 고유 질문. 선택 횟수는 세지 않으며 서버 공식 정의는 미확정입니다." description={`전체 답 없음률: ${questionRatio(counts.noAnswer, counts.total)}. 비중 분모: 조회 전체 질문. 의도별 답 없음률 분모: 해당 의도 질문. 의도별 선택률 분모: 해당 의도 후보 제시 질문.`} />
      {!rows.length ? <FeedbackState state="empty" title={all.length ? '필터 결과가 없습니다.' : '집계할 질문 통계가 없습니다.'} onRetry={retry} /> : <>
        <Card title="자주 묻는 의도 TOP10 · 질문 수 내림차순"><p>동률: 의도 이름 오름차순 · 미분류 포함 · 질문 열은 질문 수입니다.</p><Table rowKey="intent" dataSource={intents.slice(0, 10)} pagination={false} scroll={{ x: 800 }} columns={[
          { title: '의도', render: (_, r) => <Button type="link" onClick={() => setSelected(r.intent)}>{r.intent}</Button> }, { title: '질문 수', dataIndex: 'total' }, { title: '비중', render: (_, r) => questionRatio(r.total, counts.total) }, { title: '답 없음', dataIndex: 'noAnswer' }, { title: '답 없음률', render: (_, r) => questionRatio(r.noAnswer, r.total) }, { title: '후보 선택률', render: (_, r) => questionRatio(r.selected, r.presented) },
        ]} /></Card>
        <div className="question-charts"><Card title="답 없음 유형 요약">{noAnswerTypes(rows).map(r => <p key={r.label}>{r.label}: <strong>{r.count}건</strong> · {questionRatio(r.count, counts.noAnswer)}</p>)}<small>유형 비중 분모: 조회 답 없음 질문. 결과와 사용자 표시를 질문 단위 합집합으로 집계합니다.</small></Card>
        <Card title="주별 질문 · 답 없음"><p>주 시작일 (월요일, KST) · 주별 전체 질문이 비율 분모</p>{weeks.map(r => <div key={r.week} className="question-week"><span>{r.week} · 질문 {r.total} / 답 없음 {r.noAnswer} · {questionRatio(r.noAnswer, r.total)}</span><meter aria-label={`${r.week} 질문 수`} min={0} max={Math.max(...weeks.map(w => w.total), 1)} value={r.total} /><meter aria-label={`${r.week} 답 없음 수`} min={0} max={Math.max(...weeks.map(w => w.total), 1)} value={r.noAnswer} /></div>)}</Card></div>
      </>}
      <Card title="문서 개선 검토"><Button disabled>문서 목록 → (연결 대기)</Button><p>문서 목록은 후속 W28 범위입니다.</p></Card>
    </>}
    <Drawer title="선택 분류 집계" open={!!selected} onClose={() => setSelected(undefined)}>{detail && <><h3>{detail.intent}</h3><p>질문 {detail.total}건 · 응답 있음 {detail.answered}건 · 답 없음 {detail.noAnswer}건</p><p>비중 {questionRatio(detail.total, counts.total)}</p><p>답 없음률 {questionRatio(detail.noAnswer, detail.total)}</p><p>후보 선택률 {questionRatio(detail.selected, detail.presented)}</p><p>현재 적용한 기간·조직·영역·분류의 집계입니다.</p></>}</Drawer>
  </div>;
}
