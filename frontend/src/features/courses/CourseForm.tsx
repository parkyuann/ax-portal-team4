import { Alert, Button, Card, Form, Input, InputNumber, Select } from 'antd';
import dayjs from 'dayjs';
import { CalendarDatePicker } from '../../shared/design-system/index.ts';
import { useRef, useState } from 'react';
import {
  areas, organizations, users, type CourseFields, type CourseSaveResult,
} from './courseWrite.ts';

type FormValues = Omit<CourseFields, 'assignees'> & {
  externalKey: string;
  assignments?: Record<string, string[]>;
};

const required = [{ required: true, message: '필수 입력 항목입니다.' }];

const dateFormat = 'YYYY-MM-DD';
const dateFieldProps = {
  getValueProps: (value?: string) => ({ value: value ? dayjs(value) : null }),
  getValueFromEvent: (_: unknown, date: string) => date,
};

export function CourseForm({ initial, listHref, cancelHref, onSave }: {
  initial?: FormValues;
  listHref: string;
  cancelHref: string;
  onSave: (fields: CourseFields & { externalKey: string }) => CourseSaveResult | Promise<CourseSaveResult>;
}) {
  const [form] = Form.useForm<FormValues>();
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const savingRef = useRef(false);
  const name = Form.useWatch('name', form);
  const startDate = Form.useWatch('startDate', form);
  const endDate = Form.useWatch('endDate', form);
  const periodChanged = initial && (startDate ?? initial.startDate) !== initial.startDate ||
    initial && (endDate ?? initial.endDate) !== initial.endDate;
  const title = initial ? '과정 정보 수정' : '과정 등록·담당자 지정';

  async function submit({ assignments, ...fields }: FormValues) {
    if (savingRef.current) return;
    savingRef.current = true;
    setSaving(true);
    try {
      setError('');
      const result = await onSave({
        ...fields,
        assignees: areas.flatMap(({ value: areaId }) => {
          const userIds = assignments?.[areaId];
          return userIds?.length ? [{ areaId, userIds }] : [];
        }),
      });
      if ('code' in result) {
        if (result.field && result.field !== 'assignees' && result.field !== 'businessId') {
          form.setFields([{ name: result.field, errors: [result.message] }]);
          form.scrollToField(result.field, { focus: true });
        } else {
          setError(result.message);
        }
      }
    } catch {
      setError('저장하지 못했습니다. 입력값을 확인하고 다시 시도해 주세요.');
    } finally {
      savingRef.current = false;
      setSaving(false);
    }
  }

  return <Form form={form} layout="vertical" disabled={saving} initialValues={initial} onFinish={submit} scrollToFirstError
    onValuesChange={() => setError('')}>
    <div className="mb-5 flex flex-wrap items-center justify-between gap-2">
      <h2 className="text-xl font-bold">{title}</h2>
      <Button disabled={saving} href={listHref}>목록으로</Button>
    </div>
    <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(220px,30%)]">
      <div className="grid gap-5">
        <Card title="과정 기본 정보">
          <Form.Item name="name" label="과정명" rules={[{ required: true, whitespace: true, message: '과정명을 입력해 주세요.' }]}>
            <Input />
          </Form.Item>
          <div className="grid gap-x-4 sm:grid-cols-2">
            <Form.Item name="startDate" label="시작일" rules={required} {...dateFieldProps}>
              <CalendarDatePicker className="w-full" format={dateFormat} />
            </Form.Item>
            <Form.Item name="endDate" label="종료일" {...dateFieldProps} dependencies={['startDate']} rules={[...required, ({ getFieldValue }) => ({
              validator: (_, value) => !value || !getFieldValue('startDate') || value >= getFieldValue('startDate')
                ? Promise.resolve() : Promise.reject(new Error('종료일은 시작일과 같거나 이후여야 합니다.')),
            })]}><CalendarDatePicker className="w-full" format={dateFormat} /></Form.Item>
          </div>
          <Form.Item name="externalKey" label="외부 키" rules={[{ required: true, whitespace: true, message: '외부 키를 입력해 주세요.' }]}
            extra={initial ? '등록 시 지정한 외부 키입니다.' : '외부 시스템의 과정 식별 키입니다. 저장 시 사업 내 중복을 확인합니다.'}>
            <Input readOnly={Boolean(initial)} />
          </Form.Item>
          <div className="grid gap-x-4 sm:grid-cols-2">
            <Form.Item name="capacity" label="정원" rules={[...required, {
              type: 'integer', min: 0, message: '정원은 0 이상의 정수여야 합니다.',
            }]}><InputNumber className="w-full" controls={false} /></Form.Item>
            <Form.Item name="lengthType" label="과정 유형" rules={required}>
              <Select options={[{ value: 'LONG', label: '장기' }, { value: 'SHORT', label: '단기' }]} />
            </Form.Item>
          </div>
        </Card>
        <Card title="담당자 지정">
          <Form.Item name="orgUnitId" label="조직 단위" rules={required}><Select options={organizations} /></Form.Item>
          {areas.map(area => <Form.Item key={area.value} name={['assignments', area.value]} label={area.label + ' 담당자'}>
            <Select mode="multiple" allowClear options={users} placeholder="담당자 선택 (복수 선택 가능)" />
          </Form.Item>)}
        </Card>
        {periodChanged && <Alert type="warning" showIcon
          title="기간을 변경하면 완료된 할 일은 유지되고 미완료 할 일의 마감이 재계산됩니다." />}
        {error && <Alert type="error" showIcon title={error} />}
        <div className="flex justify-end gap-2">
          <Button disabled={saving} href={cancelHref}>취소</Button>
          <Button type="primary" htmlType="submit" loading={saving}>{initial ? '변경 저장' : '과정 등록'}</Button>
        </div>
      </div>
      <Card title={initial ? '수정 요약' : '등록 요약'}>
        <strong>{name || '과정명 미입력'}</strong>
        <p className="ds-muted">{startDate || '시작일'} ~ {endDate || '종료일'}</p>
        <p>{initial ? '저장 후 상세에서 재계산 결과를 확인할 수 있습니다.' : '등록 후 적용 결과에서 생성된 할 일과 마감 조정 사유를 확인합니다.'}</p>
      </Card>
    </div>
  </Form>;
}

