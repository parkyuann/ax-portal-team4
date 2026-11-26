import { Card, Progress } from 'antd';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';

function percent(done: number, total: number) {
  return total ? Math.round((done / total) * 100) : 0;
}

export function LeaderAreaProgress({
  organizationName,
  counts,
  areas,
}: {
  organizationName: string;
  counts: { total: number; done: number; awaitingReview: number };
  areas: { name: string; done: number; total: number }[];
}) {
  const overall = percent(counts.done, counts.total);
  return (
    <Card
      className="leader-area-progress mt-5 [&_p]:mt-1 [&_p]:mb-0 [&_.ds-muted]:text-xs"
      title="조직 · 영역별 진행률"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <div>
          <strong>{organizationName}</strong>
          <p className="ds-muted">
            {counts.done} / {counts.total}건 완료 제출
          </p>
        </div>
        <strong className="leader-area-percent text-2xl font-bold text-(--ds-link)">{overall}%</strong>
      </div>
      {areas.length ? (
        <ul className="my-4 grid list-none gap-3 p-0">
          {areas.map((area) => {
            const rate = percent(area.done, area.total);
            return (
              <li key={area.name}>
                <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
                  <strong>{area.name}</strong>
                  <span className="ds-muted">
                    {area.done} / {area.total}건 · {rate}%
                  </span>
                </div>
                <Progress percent={rate} showInfo={false} aria-label={`${area.name} 완료 제출률`} />
              </li>
            );
          })}
        </ul>
      ) : (
        <FeedbackState state="empty" title="표시할 영역이 없습니다." />
      )}
      <div className="mt-3 flex flex-wrap gap-2">
        <StatusTag tone="success">리더 확인 완료 {counts.done - counts.awaitingReview}건</StatusTag>
        <StatusTag tone="warning" lightProgress>
          리더 확인 대기 {counts.awaitingReview}건
        </StatusTag>
      </div>
    </Card>
  );
}
