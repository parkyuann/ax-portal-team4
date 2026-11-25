export function AssigneeSummary({ summary }: { summary: { total: number; overdue: number; dueToday: number; completed: number } }) {
  const metrics = [
    { label: '전체 할 일', value: summary.total, detail: '배정된 업무', color: 'text-(--ds-text)' },
    { label: '마감 지남', value: summary.overdue, detail: '확인 필요', color: 'text-(--ds-danger)' },
    { label: '오늘 마감', value: summary.dueToday, detail: '오늘 포함', color: 'text-(--ds-deadlineText)' },
    { label: '완료', value: summary.completed, detail: '리더 확인 대기 포함', color: 'text-(--ds-text)' },
  ];
  return <section className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,170px),1fr))] gap-4" aria-label="핵심 현황">
    {metrics.map(({ label, value, detail, color }) => <div key={label} className="rounded-(--ds-radius-control) bg-(--ds-workspaceSurface) p-5 shadow-(--ds-shadow)"><p className="mb-2 text-sm text-(--ds-secondary)">{label}</p><div className="flex flex-wrap items-baseline justify-between gap-2"><strong className={color + ' text-[28px]'}>{value}</strong><span className="text-xs text-(--ds-secondary)">{detail}</span></div></div>)}
  </section>;
}
