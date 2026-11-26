const dayMs = 86_400_000;
export function courseCalendar(startDate: string, endDate: string, today: string) {
  const start = Date.parse(startDate + 'T00:00:00Z');
  const end = Date.parse(endDate + 'T00:00:00Z');
  const current = Date.parse(today + 'T00:00:00Z');
  if (
    ![start, end, current].every(Number.isFinite) ||
    end < start ||
    [startDate, endDate, today].some(
      (date, index) => new Date([start, end, current][index]).toISOString().slice(0, 10) !== date,
    )
  )
    return null;
  return {
    elapsed: Math.max(0, Math.floor((Math.min(current, end) - start) / dayMs)),
    remaining: Math.max(0, Math.ceil((end - Math.max(current, start)) / dayMs)),
  };
}
