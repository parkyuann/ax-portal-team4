import { Alert, Button, Card, Form, Input, InputNumber, Select, Table } from 'antd';
import dayjs from 'dayjs';
import { CalendarDatePicker } from '../../shared/design-system/index.ts';
import { useRef, useState } from 'react';
import { CourseCreationConfirmation } from './CourseCreationConfirmation.tsx';
import type { SchedulePreview } from './courseSchedulePreview.ts';
import { courseDurationSummary, LONG_COURSE_DAYS } from './courseLength.ts';
import {
  areas as previewAreas,
  organizations as previewOrganizations,
  users as previewUsers,
  type CourseFields,
  type CourseSaveResult,
} from './courseWrite.ts';
import backIcon from './course-form-back.svg';

type FormValues = Omit<CourseFields, 'assignees' | 'lengthType'> & {
  externalKey: string;
  assignments?: Record<string, string[]>;
};
type CourseInput = CourseFields & { externalKey: string };
type Option = { value: string; label: string };
const required = [{ required: true, message: '필수 입력 항목입니다.' }];
const dateFieldProps = {
  getValueProps: (value?: string) => ({ value: value ? dayjs(value) : null }),
  getValueFromEvent: (value: dayjs.Dayjs | null) => value?.format('YYYY-MM-DD') ?? '',
};
const card = 'min-w-0 rounded-xl! bg-(--ds-workspaceSurface)! [&_.ant-card-head]:border-b-0!';

export function CourseForm({
  initial,
  listHref,
  cancelHref,
  onSave,
  lookup,
  onBack,
  onCheckKey,
  onPreview,
}: {
  lookup?: {
    areas: Option[];
    organizations: Option[];
    users: Option[];
    orgLeaders?: Record<string, string[]>;
    areaLeaders?: Record<string, string[]>;
  };
  initial?: FormValues;
  listHref: string;
  cancelHref: string;
  onBack?: () => void;
  onCheckKey?: (key: string) => Promise<boolean>;
  onPreview?: (fields: CourseFields, signal: AbortSignal) => Promise<SchedulePreview>;
  onSave: (fields: CourseInput) => CourseSaveResult | Promise<CourseSaveResult>;
}) {
  const { areas, organizations, users, orgLeaders, areaLeaders } = lookup ?? {
    areas: previewAreas,
    organizations: previewOrganizations,
    users: previewUsers,
  };
  const [form] = Form.useForm<FormValues>();
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [pending, setPending] = useState<CourseInput>();
  const [checking, setChecking] = useState(false);
  const [keyCheck, setKeyCheck] = useState<{ key: string; duplicate?: boolean }>();
  const savingRef = useRef(false);
  const startDate = Form.useWatch('startDate', form);
  const endDate = Form.useWatch('endDate', form);
  const orgUnitId = Form.useWatch('orgUnitId', form);
  const externalKey = Form.useWatch('externalKey', form);
  const durationSummary = courseDurationSummary(startDate, endDate);
  const periodChanged =
    initial &&
    ((startDate ?? initial.startDate) !== initial.startDate || (endDate ?? initial.endDate) !== initial.endDate);

  async function checkKey() {
    if (!onCheckKey || checking) return;
    const key = String(form.getFieldValue('externalKey') ?? '').trim();
    if (!key) {
      await form.validateFields(['externalKey']).catch(() => {});
      return;
    }
    setChecking(true);
    try {
      setKeyCheck({ key, duplicate: await onCheckKey(key) });
    } catch {
      setKeyCheck({ key });
    } finally {
      setChecking(false);
    }
  }

  async function save(fields: CourseInput) {
    if (savingRef.current) return;
    savingRef.current = true;
    setSaving(true);
    try {
      setError('');
      const result = await onSave(fields);
      setPending(undefined);
      if ('code' in result) {
        if (
          result.field &&
          result.field !== 'assignees' &&
          result.field !== 'businessId' &&
          result.field !== 'lengthType'
        ) {
          form.setFields([{ name: result.field, errors: [result.message] }]);
          form.scrollToField(result.field, { focus: true });
        } else setError(result.message);
      }
    } catch {
      setPending(undefined);
      setError('저장하지 못했습니다. 입력값을 확인하고 다시 시도해 주세요.');
    } finally {
      savingRef.current = false;
      setSaving(false);
    }
  }

  function submit(values: FormValues) {
    // 길이 구분은 서버가 기간으로 정하므로 보내지 않는다(수정 화면 초기값에 남아 있어도 뺀다).
    const { assignments, lengthType: _ignored, ...fields } = values as FormValues & Pick<CourseFields, 'lengthType'>;
    const input: CourseInput = {
      ...fields,
      name: fields.name.trim(),
      externalKey: fields.externalKey.trim(),
      assignees: Object.entries(assignments ?? {}).flatMap(([areaId, userIds]) =>
        userIds?.length ? [{ areaId, userIds }] : [],
      ),
    };
    if (initial) void save(input);
    else if (keyCheck?.key === input.externalKey && keyCheck?.duplicate) {
      form.setFields([{ name: 'externalKey', errors: ['이미 사용 중인 외부 키입니다.'] }]);
    } else setPending(input);
  }

  const keyMessage =
    keyCheck && keyCheck.key === externalKey?.trim()
      ? keyCheck.duplicate === undefined
        ? '중복 여부를 조회하지 못했습니다.'
        : keyCheck.duplicate
          ? '이미 사용 중인 외부 키입니다.'
          : '✓ 사용 가능한 외부 키입니다.'
      : undefined;
  const pickerProps = {
    className: 'w-full',
  };

  return (
    <div className="mx-auto w-full max-w-[1624px]">
      <Form
        form={form}
        layout="vertical"
        disabled={saving}
        initialValues={initial}
        onFinish={submit}
        scrollToFirstError
        onValuesChange={() => setError('')}
      >
        <header className="mb-5 grid gap-3">
          <div>
            <Button
              type="text"
              aria-label="목록으로"
              href={onBack ? undefined : listHref}
              onClick={onBack}
              disabled={saving}
              icon={<img src={backIcon} alt="" className="[[data-theme=dark]_&]:invert" />}
            />
          </div>
          <h1 className="m-0 text-[28px] leading-10 font-bold">{initial ? '과정 정보 수정' : '과정 등록'}</h1>
          <p className="m-0 text-xs text-(--ds-secondary)">
            {initial
              ? '과정 정보와 담당자 배정을 수정합니다.'
              : '새 과정을 등록하고 자동 생성할 업무의 담당자를 지정합니다.'}
          </p>
        </header>
        <div className="grid min-w-0 grid-cols-1 items-start gap-5 md:max-xl:gap-3 md:grid-cols-[minmax(0,0.94fr)_minmax(0,1.06fr)]">
          <Card
            title="1. 과정 기본 정보"
            extra={<span className="text-xs text-(--ds-secondary)">* 필수 입력</span>}
            className={card}
          >
            <Form.Item
              name="name"
              label="과정명"
              rules={[{ required: true, whitespace: true, message: '과정명을 입력해 주세요.' }]}
            >
              <Input maxLength={200} />
            </Form.Item>
            <div className="grid gap-x-3 sm:grid-cols-2 sm:max-[960px]:grid-cols-1 [&_.ant-picker]:min-w-0 [&_.ant-picker-input]:min-w-0">
              <Form.Item name="startDate" label="시작일" rules={required} {...dateFieldProps}>
                <CalendarDatePicker {...pickerProps} />
              </Form.Item>
              <Form.Item
                name="endDate"
                label="종료일"
                {...dateFieldProps}
                dependencies={['startDate']}
                rules={[
                  ...required,
                  ({ getFieldValue }) => ({
                    validator: (_, value) =>
                      !value || !getFieldValue('startDate') || value >= getFieldValue('startDate')
                        ? Promise.resolve()
                        : Promise.reject(new Error('종료일은 시작일과 같거나 이후여야 합니다.')),
                  }),
                ]}
              >
                <CalendarDatePicker {...pickerProps} />
              </Form.Item>
            </div>
            {!initial && (
              <Form.Item label="적용 템플릿">
                <Input readOnly value="현재 사업의 활성 템플릿" />
              </Form.Item>
            )}
            <Form.Item
              name="externalKey"
              label="외부 키"
              rules={[{ required: true, whitespace: true, message: '외부 키를 입력해 주세요.' }]}
              extra={
                initial
                  ? '등록 시 지정한 외부 키입니다.'
                  : '외부 시스템의 과정 식별 키입니다. 등록 전 중복 여부를 확인합니다.'
              }
            >
              <Input maxLength={100} readOnly={Boolean(initial)} />
            </Form.Item>
            {!initial && onCheckKey && (
              <div className="mb-5 flex items-center justify-between gap-3">
                <span
                  role="status"
                  className={
                    'text-xs ' + (keyCheck?.duplicate === false ? 'text-(--ds-success)' : 'text-(--ds-secondary)')
                  }
                >
                  {keyMessage}
                </span>
                <Button loading={checking} onClick={() => void checkKey()}>
                  중복 확인
                </Button>
              </div>
            )}
            <div className="grid gap-x-4 sm:grid-cols-2">
              <Form.Item
                name="capacity"
                label="정원"
                rules={[
                  ...required,
                  {
                    type: 'integer',
                    min: 0,
                    message: '정원은 0 이상의 정수여야 합니다.',
                  },
                ]}
              >
                <InputNumber className="w-full" controls={false} />
              </Form.Item>
              <Form.Item
                label="과정 유형"
                extra={`기간(시작일·종료일 포함)이 ${LONG_COURSE_DAYS}일 이상이면 장기, 미만이면 단기로 자동 판정됩니다.`}
              >
                <Input
                  readOnly
                  aria-live="polite"
                  value={durationSummary ?? ''}
                  placeholder="시작일과 종료일을 선택하면 표시됩니다."
                />
              </Form.Item>
            </div>
          </Card>
          <div className="grid min-w-0 gap-5">
            <Card title="2. 담당자 지정" className={card}>
              <Form.Item name="orgUnitId" label="소속 조직" rules={required}>
                <Select options={organizations} />
              </Form.Item>
              <Table<Option>
                size="middle"
                rowKey="value"
                dataSource={areas}
                pagination={false}
                scroll={{ x: 250 }}
                className="[&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead_th]:text-xs"
                columns={[
                  { title: '업무 영역', render: (_, area) => <strong>{area.label}</strong> },
                  {
                    title: '배정 담당자',
                    width: '48%',
                    render: (_, area) => (
                      <Form.Item name={['assignments', area.value]} noStyle>
                        <Select
                          aria-label={area.label + ' 담당자'}
                          className="w-full"
                          mode="multiple"
                          allowClear
                          options={users}
                          placeholder="담당자 선택"
                        />
                      </Form.Item>
                    ),
                  },
                  {
                    title: '리더',
                    render: (_, area) =>
                      [...new Set([...(orgLeaders?.[orgUnitId] ?? []), ...(areaLeaders?.[area.value] ?? [])])].join(
                        ' · ',
                      ) || '—',
                  },
                ]}
              />
              <p className="mb-0 mt-4 text-xs text-(--ds-secondary)">
                영역별 템플릿 업무를 선택한 담당자에게 배정합니다.
              </p>
            </Card>
            {periodChanged && (
              <Alert
                type="warning"
                showIcon
                title="기간을 변경하면 완료된 할 일은 유지되고 미완료 할 일의 마감이 재계산됩니다."
              />
            )}
            {error && <Alert type="error" showIcon title={error} />}
            <div className="flex flex-wrap justify-end gap-2 max-sm:[&_.ant-btn]:min-h-11">
              {initial && (
                <Button disabled={saving} href={onBack ? undefined : cancelHref} onClick={onBack}>
                  취소
                </Button>
              )}
              <Button type="primary" htmlType="submit" loading={saving}>
                {initial ? '변경 저장' : '과정 생성'}
              </Button>
            </div>
          </div>
        </div>
      </Form>
      {pending && (
        <CourseCreationConfirmation
          fields={pending}
          saving={saving}
          onPreview={onPreview}
          userLabels={new Map(users.map((user) => [user.value, user.label]))}
          onCancel={() => {
            if (!saving) setPending(undefined);
          }}
          onConfirm={() => void save(pending)}
        />
      )}
    </div>
  );
}
