import { DatePicker, type DatePickerProps } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import type { ComponentProps } from 'react';
import { useMediaQuery } from './useMediaQuery.ts';
import calendarIcon from './calendar.svg';

const displayFormat = 'YYYY. MM. DD.';
const placementProps = { placement: 'bottomLeft', popupAlign: { overflow: { adjustX: 1, adjustY: 0 } } } as const;
const suffixIcon = <img src={calendarIcon} alt="" className="[[data-theme=dark]_&]:invert" />;

type SingleDatePickerProps = DatePickerProps<Dayjs, false>;

export function CalendarDatePicker(props: SingleDatePickerProps) {
  return <DatePicker format={displayFormat} suffixIcon={suffixIcon} {...props} {...placementProps} />;
}

export function CalendarDateField({
  value,
  onChange,
  ...props
}: Omit<SingleDatePickerProps, 'value' | 'onChange'> & {
  value?: string;
  onChange?: (value: string) => void;
}) {
  return (
    <CalendarDatePicker
      {...props}
      value={value ? dayjs(value) : null}
      onChange={(date) => onChange?.(date?.format('YYYY-MM-DD') ?? '')}
    />
  );
}

// 두 달을 나란히 띄우는 기간 선택 팝업은 폰 폭을 넘으므로, 폰에서는 한 달씩 넘기는 하단 시트로 표시한다.
export function CalendarRangePicker(props: ComponentProps<typeof DatePicker.RangePicker>) {
  const phone = useMediaQuery('(max-width: 639.98px)');
  if (!phone)
    return <DatePicker.RangePicker format={displayFormat} suffixIcon={suffixIcon} {...props} {...placementProps} />;
  return (
    <DatePicker.RangePicker
      format={displayFormat}
      suffixIcon={suffixIcon}
      inputReadOnly
      {...props}
      classNames={{ ...props.classNames, popup: { root: 'calendar-range-sheet' } }}
      placement="bottomLeft"
    />
  );
}
