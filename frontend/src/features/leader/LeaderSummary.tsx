import { Card } from 'antd';
import './leader-summary.css';

export function LeaderSummary({ counts, activeCourses, organizationName }: { counts: { total: number; done: number; overdue: number; awaitingReview: number }; activeCourses: number; organizationName: string }) {
  const metrics = [
    { label: '미완료 업무', value: counts.total - counts.done, note: `전체 ${counts.total}건` },
    { label: '마감 지남', value: counts.overdue, note: '미완료 중', tone: 'danger' },
    { label: '리더 확인 대기', value: counts.awaitingReview, note: '담당자 제출', tone: 'accent' },
    { label: '진행 중 과정', value: activeCourses, note: organizationName },
  ];

  return <section className="grid grid-cols-1 gap-4 min-[481px]:grid-cols-2 min-[1001px]:grid-cols-4" aria-label="리더 업무 요약">
    {metrics.map(({ label, value, note, tone }) => <Card key={label} className="leader-summary-card">
      <dl>
        <dt>{label}</dt>
        <dd><strong data-tone={tone}>{value}</strong><span>{note}</span></dd>
      </dl>
    </Card>)}
  </section>;
}
