import { DatePicker, type DatePickerProps } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import type { ComponentProps } from 'react';
import calendarIcon from './calendar.svg';

const displayFormat = 'YYYY. MM. DD.';
const placementProps = { placement: 'bottomLeft', popupAlign: { overflow: { adjustX: 1, adjustY: 0 } } } as const;
const suffixIcon = <img src={calendarIcon} alt="" className="[[data-theme=dark]_&]:invert" />;

type SingleDatePickerProps = DatePickerProps<Dayjs, false>;

export function CalendarDatePicker(props: SingleDatePickerProps) {
  return <DatePicker format={displayFormat} suffixIcon={suffixIcon} {...props} {...placementProps} />;
}

export function CalendarDateField({ value, onChange, ...props }: Omit<SingleDatePickerProps, 'value' | 'onChange'> & {
  value?: string;
  onChange?: (value: string) => void;
}) {
  return <CalendarDatePicker {...props} value={value ? dayjs(value) : null}
    onChange={date => onChange?.(date?.format('YYYY-MM-DD') ?? '')} />;
}

export function CalendarRangePicker(props: ComponentProps<typeof DatePicker.RangePicker>) {
  return <DatePicker.RangePicker format={displayFormat} suffixIcon={suffixIcon} {...props} {...placementProps} />;
}
