import { Card } from 'antd';
import './assignee-summary.css';

export function AssigneeSummary({ summary }: { summary: { overdue: number; dueToday: number; dueSoon: number; pendingReview: number; reviewed: number; dateLabel: string } }) {
  const metrics = [
    { label: '마감 지남', value: summary.overdue, detail: '우선 확인', tone: 'danger' },
    { label: '오늘 마감', value: summary.dueToday, detail: summary.dateLabel, tone: 'primary' },
    { label: '마감 임박', value: summary.dueSoon, detail: '다음 3영업일' },
    { label: '리더 확인 대기', value: summary.pendingReview, detail: `리더 확인 완료 ${summary.reviewed}` },
  ];

  return <section className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,170px),1fr))] gap-4" aria-label="핵심 현황">
    {metrics.map(({ label, value, detail, tone }) => (
      <Card key={label} className="assignee-summary-card">
        <p className="assignee-summary-label">{label}</p>
        <div className="assignee-summary-metric flex items-baseline justify-between gap-2">
          <strong data-tone={tone}>{value}</strong>
          <span>{detail}</span>
        </div>
      </Card>
    ))}
  </section>;
}
