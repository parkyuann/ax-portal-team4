import { DatePicker, type DatePickerProps } from 'antd';

export function CalendarDatePicker(props: DatePickerProps) {
  return <DatePicker {...props} placement="bottomLeft" popupAlign={{ overflow: { adjustX: 1, adjustY: 0 } }} />;
}
