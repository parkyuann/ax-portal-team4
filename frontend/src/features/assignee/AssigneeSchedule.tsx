import { useState } from 'react';
import { Select } from 'antd';
import type { AssigneeHomeContent } from './assigneeHomeContent.ts';

export function AssigneeSchedule({ today, schedules }: { today: string; schedules: AssigneeHomeContent['schedules'] }) {
  const [year, setYear] = useState(Number(today.slice(0, 4)));
  const [month, setMonth] = useState(Number(today.slice(5, 7)));
  const [selected, setSelected] = useState(today);
  const first = new Date(Date.UTC(year, month - 1, 1));
  const offset = (first.getUTCDay() + 6) % 7;
  const count = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const cells = Math.ceil((offset + count) / 7) * 7;
  const years = [
    ...new Set([
      Number(today.slice(0, 4)) - 1,
      Number(today.slice(0, 4)),
      Number(today.slice(0, 4)) + 1,
      ...schedules.map((item) => Number(item.startDate.slice(0, 4))),
    ]),
  ].sort();
  const displayDate = (date: string) => `${date.slice(5, 7)}/${date.slice(8)}`;
  const selectedEvents = schedules.filter((item) => selected >= item.startDate && selected <= item.endDate);
  const monthStart = `${year}-${String(month).padStart(2, '0')}-01`;
  const events = selectedEvents.length
    ? selectedEvents
    : schedules.filter((item) => item.endDate >= monthStart).slice(0, 3);
  return (
    <section
      className="min-w-0 rounded-(--ds-radius-card) bg-(--ds-workspaceSurface) p-6 shadow-(--ds-shadow) min-[1401px]:min-h-[322px] sm:max-[1100px]:col-span-2 max-sm:order-5 max-sm:p-5"
      aria-labelledby="assignee-calendar-title"
    >
      <div className="grid h-full grid-cols-[minmax(0,251fr)_minmax(0,358fr)] gap-6 max-[600px]:grid-cols-1">
        <div className="min-w-0">
          <header className="mb-4 flex items-center justify-between gap-2">
            <h2 id="assignee-calendar-title" className="m-0 text-lg font-bold">
              일정
            </h2>
            <div className="flex min-w-0 gap-2">
              <Select
                size="small"
                aria-label="일정 연도"
                value={year}
                onChange={(value) => {
                  setYear(value);
                  setSelected(`${value}-${String(month).padStart(2, '0')}-01`);
                }}
                options={years.map((value) => ({ value, label: `${value}년` }))}
                className="w-[90px]"
              />
              <Select
                size="small"
                aria-label="일정 월"
                value={month}
                onChange={(value) => {
                  setMonth(value);
                  setSelected(`${year}-${String(value).padStart(2, '0')}-01`);
                }}
                options={Array.from({ length: 12 }, (_, i) => ({ value: i + 1, label: `${i + 1}월` }))}
                className="w-[72px]"
              />
            </div>
          </header>
          <div className="grid grid-cols-7 border-0 border-b border-solid border-(--ds-border) pb-2 text-center text-xs">
            {['월', '화', '수', '목', '금', '토', '일'].map((day) => (
              <span key={day}>{day}</span>
            ))}
          </div>
          <div className="mt-2 grid grid-cols-7 gap-y-1">
            {Array.from({ length: cells }, (_, i) => {
              const date = new Date(Date.UTC(year, month - 1, i - offset + 1));
              const key = date.toISOString().slice(0, 10);
              const inMonth = date.getUTCMonth() === month - 1;
              return (
                <button
                  key={key}
                  type="button"
                  aria-label={`${key} 일정`}
                  aria-current={key === today ? 'date' : undefined}
                  aria-pressed={key === selected}
                  onClick={() => setSelected(key)}
                  className={`min-h-[26px] rounded border-0 bg-transparent p-0 text-xs hover:bg-(--ds-subtle) aria-pressed:bg-(--ds-brandTintOnSurface) aria-pressed:text-(--ds-link) ${inMonth ? 'text-(--ds-text)' : 'text-(--ds-disabled)'}`}
                >
                  {date.getUTCDate()}
                </button>
              );
            })}
          </div>
        </div>
        <div className="min-w-0 border-0 border-l border-solid border-(--ds-border) pl-6 max-[600px]:border-l-0 max-[600px]:pl-0">
          <div className="overflow-hidden rounded-lg border border-solid border-(--ds-border) bg-(--ds-workspace)">
            {events.length ? (
              events.map((item, index) => (
                <div
                  key={item.id}
                  className={`flex items-start gap-3 px-4 py-3 text-[10px] ${index ? 'border-0 border-t border-solid border-(--ds-border)' : ''}`}
                >
                  <strong
                    className={`shrink-0 ${item.kind === 'leave' ? 'text-(--ds-success)' : 'text-(--ds-danger)'}`}
                  >
                    {item.kind === 'leave' ? '휴가' : '공휴일'}
                  </strong>
                  <span className="wrap-anywhere">
                    {displayDate(item.startDate)}
                    {item.endDate !== item.startDate && `–${displayDate(item.endDate)}`} {item.title}
                  </span>
                </div>
              ))
            ) : (
              <p className="p-4 text-xs text-(--ds-secondary)">등록된 일정이 없습니다.</p>
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
