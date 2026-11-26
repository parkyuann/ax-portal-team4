import { useEffect, useState } from 'react';
import { Alert, Button, Form, Input, Modal, Select, Table } from 'antd';
import dayjs from 'dayjs';
import { CalendarDateField, FeedbackState } from '../../../shared/design-system/index.ts';
import { validHolidayDate } from '../../courses/preview/holidayMock.ts';
import { AdminSettingsPanel, settingsTableClass } from './AdminSettingsPanel.tsx';
import { ApiError, request } from '../../../shared/api/http.ts';

type Holiday = { id: string; date: string; name: string; source: 'API' | 'MANUAL' };
type HolidayInput = Pick<Holiday, 'date' | 'name'>;
const path = '/admin/holidays';
const holidayErrors: Record<string, string> = {
  HOLIDAY_ALREADY_EXISTS: '이미 등록된 공휴일 또는 휴무일입니다.',
  HOLIDAY_NOT_MANUAL: '수동으로 등록한 회사 휴무일만 삭제할 수 있습니다.',
};

export function AdminHolidays() {
  const [year, setYear] = useState(new Date().getFullYear());
  const [source, setSource] = useState<Holiday['source']>();
  const [rows, setRows] = useState<Holiday[]>();
  const [revision, reload] = useState(0);
  const [listError, setListError] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [busy, setBusy] = useState(false);
  const [refreshSummary, setRefreshSummary] = useState('');
  const [deleting, setDeleting] = useState<Holiday>();
  const [form] = Form.useForm<HolidayInput>();

  useEffect(() => {
    const controller = new AbortController();
    setRows(undefined);
    setListError(false);
    request<{ items: Holiday[] }>(path + '?year=' + year, { signal: controller.signal })
      .then((result) => {
        if (!controller.signal.aborted) setRows(result.items);
      })
      .catch(() => {
        if (!controller.signal.aborted) setListError(true);
      });
    return () => controller.abort();
  }, [year, revision]);

  async function save(action: () => Promise<unknown>, onSuccess?: () => void) {
    if (busy) return;
    setBusy(true);
    setSaveError('');
    try {
      await action();
      onSuccess?.();
      reload((value) => value + 1);
    } catch (cause) {
      setSaveError(
        cause instanceof ApiError
          ? (holidayErrors[cause.code ?? ''] ?? cause.message)
          : '공휴일·휴무일 변경에 실패했습니다.',
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="grid gap-5">
      {saveError && !deleting && <Alert title={saveError} type="error" showIcon />}
      <div className="grid min-w-0 grid-cols-1 gap-5 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
        <AdminSettingsPanel title="공휴일·휴무일 목록">
          <div className="flex flex-wrap gap-2">
            <Select
              aria-label="연도"
              value={year}
              onChange={setYear}
              options={Array.from({ length: 101 }, (_, index) => ({ value: 2000 + index, label: 2000 + index + '년' }))}
            />
            <Select
              aria-label="출처"
              value={source}
              onChange={setSource}
              allowClear
              placeholder="전체 출처"
              options={[
                { value: 'API', label: '공휴일 API' },
                { value: 'MANUAL', label: '수동 등록' },
              ]}
            />
          </div>
          {listError ? (
            <FeedbackState state="error" onRetry={() => reload((value) => value + 1)} />
          ) : (
            <Table
              className={settingsTableClass}
              rowKey="id"
              loading={!rows}
              pagination={{ size: 'small', pageSize: 5, hideOnSinglePage: true, showSizeChanger: false }}
              scroll={{ x: 460 }}
              dataSource={rows?.filter((row) => !source || row.source === source)}
              columns={[
                {
                  title: '날짜',
                  dataIndex: 'date',
                  render: (date) => <strong className="whitespace-nowrap">{date.replaceAll('-', '.')}.</strong>,
                },
                { title: '공휴일·휴무일', dataIndex: 'name' },
                {
                  title: '출처',
                  render: (_, row) => (
                    <span className="whitespace-nowrap rounded bg-(--ds-subtle) px-2 py-1 text-xs text-(--ds-secondary)">
                      {row.source === 'API' ? '공휴일 API' : '수동 등록'}
                    </span>
                  ),
                },
                {
                  title: '관리',
                  render: (_, row) =>
                    row.source === 'MANUAL' && (
                      <Button
                        danger
                        size="small"
                        disabled={busy}
                        onClick={() => {
                          setSaveError('');
                          setDeleting(row);
                        }}
                      >
                        삭제
                      </Button>
                    ),
                },
              ]}
            />
          )}
        </AdminSettingsPanel>
        <AdminSettingsPanel title="휴무일 수동 등록">
          <Form
            className="flex flex-1 flex-col"
            form={form}
            layout="vertical"
            disabled={busy}
            onFinish={({ name, date }) =>
              void save(
                () => request(path, { method: 'POST', body: { date, name: name.trim() } }),
                () => {
                  form.resetFields();
                  setYear(Number(date.slice(0, 4)));
                  setSource(undefined);
                },
              )
            }
          >
            <Form.Item name="name" label="휴무일명" rules={[{ required: true, whitespace: true, max: 200 }]}>
              <Input maxLength={200} />
            </Form.Item>
            <Form.Item
              name="date"
              label="날짜"
              rules={[
                {
                  required: true,
                  validator: (_, value) =>
                    validHolidayDate(value ?? '')
                      ? Promise.resolve()
                      : Promise.reject(new Error('2000~2100년의 올바른 날짜를 입력해 주세요.')),
                },
              ]}
            >
              <CalendarDateField className="w-full" minDate={dayjs('2000-01-01')} maxDate={dayjs('2100-12-31')} />
            </Form.Item>
            <p className="text-sm text-(--ds-secondary)">등록한 휴무일은 영업일 마감 계산에 반영됩니다.</p>
            <div className="mt-auto flex justify-end pt-6">
              <Button type="primary" htmlType="submit" loading={busy}>
                휴무일 등록
              </Button>
            </div>
          </Form>
        </AdminSettingsPanel>
      </div>
      <div className="grid gap-5 xl:grid-cols-2">
        <AdminSettingsPanel title="외부 공휴일 API 연동" className="xl:min-h-[272px]">
          <p className="m-0 text-sm text-(--ds-secondary)">선택한 연도의 공휴일을 갱신합니다.</p>
          {refreshSummary && (
            <p role="status" className="rounded-md bg-(--ds-subtle) p-3">
              {refreshSummary}
            </p>
          )}
          <div className="mt-auto flex justify-end">
            <Button
              loading={busy}
              onClick={() => {
                setRefreshSummary('');
                void save(async () => {
                  const result = await request<{ added: number; removed: number; removalSkipped: boolean }>(
                    path + '/refresh',
                    { method: 'POST', body: { year } },
                  );
                  setRefreshSummary(
                    `${year}년 공휴일 · 추가 ${result.added}건, 제거 ${result.removed}건${result.removalSkipped ? ' · 기존 공휴일 제거를 건너뛰었습니다.' : ''}`,
                  );
                });
              }}
            >
              공휴일 갱신
            </Button>
          </div>
        </AdminSettingsPanel>
        <AdminSettingsPanel title="영업일 마감 당김">
          <p className="m-0 text-sm">주말과 공휴일 및 등록한 회사 휴무일을 비영업일로 사용합니다.</p>
          <p className="m-0 rounded-md bg-(--ds-brandTintOnSurface) p-3 text-sm">
            원래 마감일이 비영업일이면 직전 영업일로 당깁니다.
          </p>
        </AdminSettingsPanel>
      </div>
      <Modal
        title="휴무일을 삭제하시겠습니까?"
        open={Boolean(deleting)}
        okText="삭제"
        cancelText="취소"
        confirmLoading={busy}
        onCancel={() => {
          if (!busy) setDeleting(undefined);
        }}
        onOk={() => {
          if (deleting)
            void save(
              () => request(path + '/' + encodeURIComponent(deleting.id), { method: 'DELETE' }),
              () => setDeleting(undefined),
            );
        }}
      >
        <p>
          {deleting?.date} · {deleting?.name}
        </p>
        {saveError && <Alert title={saveError} type="error" />}
      </Modal>
    </div>
  );
}
