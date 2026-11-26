export function AssigneeSummary({
  summary,
}: {
  summary: { total: number; overdue: number; dueToday: number; completed: number };
}) {
  const metrics = [
    { label: '전체 할 일', value: summary.total, detail: '배정된 업무', color: 'text-(--ds-text)' },
    { label: '마감 지남', value: summary.overdue, detail: '확인 필요', color: 'text-(--ds-danger)' },
    { label: '오늘 마감', value: summary.dueToday, detail: '오늘 포함', color: 'text-(--ds-deadlineText)' },
    { label: '완료', value: summary.completed, detail: '리더 확인 대기 포함', color: 'text-(--ds-text)' },
  ];
  return (
    <section className="grid grid-cols-4 gap-4 max-sm:gap-2 max-sm:text-center" aria-label="핵심 현황">
      {metrics.map(({ label, value, detail, color }) => (
        <div
          key={label}
          className="rounded-(--ds-radius-control) bg-(--ds-workspaceSurface) p-5 max-[900px]:p-3 max-sm:px-1.5 max-sm:py-3 shadow-(--ds-shadow)"
        >
          <p className="mb-2 break-keep text-sm max-sm:text-[11px] text-(--ds-secondary)">{label}</p>
          <div className="flex flex-wrap items-baseline justify-between gap-2 max-sm:flex-col max-sm:items-center max-sm:gap-0">
            <strong className={color + ' text-[28px] tabular-nums max-sm:text-2xl'}>{value}</strong>
            <span className="text-xs text-(--ds-secondary) max-sm:sr-only">{detail}</span>
          </div>
        </div>
      ))}
    </section>
  );
}
