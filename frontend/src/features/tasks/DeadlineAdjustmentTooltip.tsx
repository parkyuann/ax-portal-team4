import { Tooltip } from 'antd';
import { useDesignSystem } from '../../shared/design-system/index.ts';
import { formatTaskDate } from './taskDates.ts';
import { deadlineAdjustment } from './taskOverview.ts';
import type { Task } from './types.ts';
import adjustmentIcon from './assets/deadline-adjustment.svg';
import tooltipIcon from './assets/deadline-adjustment-tooltip.svg';

export function DeadlineAdjustmentTooltip({ task }: { task: Task }) {
  const { getContainer } = useDesignSystem();
  const schedule = task.scheduleChange;
  const shifted = deadlineAdjustment(task);
  if (!schedule && !shifted) return null;

  const daysEarlier = (Date.parse(task.rawDate ?? '') - Date.parse(task.dueDate ?? '')) / 86_400_000;
  const title = schedule ? '과정 일정 변경' : '영업일 기준 마감일 조정';
  const description = schedule
    ? `기존 마감 ${formatTaskDate(schedule.previousDueDate)} → 변경 마감 ${formatTaskDate(schedule.latestDeadline.dueDate)}`
    : daysEarlier > 0
      ? `원래 기한 ${formatTaskDate(task.rawDate)} → 직전 영업일 ${formatTaskDate(task.dueDate)}로 ${daysEarlier}일 당김`
      : shifted;

  return (
    <Tooltip
      placement="bottom"
      trigger={['hover', 'focus']}
      arrow={false}
      getPopupContainer={getContainer}
      styles={{
        root: { maxWidth: 'min(338px, calc(100vw - 24px))' },
        container: {
          background: 'var(--ds-brandTint)',
          color: 'var(--ds-text)',
          borderRadius: 8,
          padding: 14,
          boxShadow: 'var(--ds-shadow)',
        },
      }}
      title={
        <div className="grid gap-1 text-xs leading-[18px]">
          <div className="flex items-start gap-1 font-bold text-(--ds-link)">
            <img src={tooltipIcon} alt="" />
            {title}
          </div>
          <p className="m-0">{description}</p>
        </div>
      }
    >
      <button
        type="button"
        aria-label={title}
        className="relative z-10 inline-flex shrink-0 items-center border-0 bg-transparent p-0"
      >
        <img src={adjustmentIcon} alt="" />
      </button>
    </Tooltip>
  );
}
