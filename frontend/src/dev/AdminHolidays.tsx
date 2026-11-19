import { useEffect, useState } from 'react';
import { Alert, Button, Card, Form, Input, Modal, Select, Table } from 'antd';
import { request } from '../features/auth/authApi.ts';
import { FeedbackState } from '../shared/design-system/index.ts';
import { validHolidayDate } from './holidayMock.ts';

type Holiday = { id: string; date: string; name: string; source: 'API' | 'MANUAL' };
type HolidayInput = Pick<Holiday, 'date' | 'name'>;
const path = '/admin/holidays';

export function AdminHolidays() {
  const [year, setYear] = useState(new Date().getFullYear());
  const [source, setSource] = useState<Holiday['source']>();
  const [rows, setRows] = useState<Holiday[]>();
  const [revision, reload] = useState(0);
  const [listError, setListError] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [busy, setBusy] = useState(false);
  const [deleting, setDeleting] = useState<Holiday>();
  const [form] = Form.useForm<HolidayInput>();

  useEffect(() => {
    const controller = new AbortController();
    setRows(undefined);
    setListError(false);
    request<{ items: Holiday[] }>(path + '?year=' + year, { signal: controller.signal })
      .then(result => { if (!controller.signal.aborted) setRows(result.items); })
      .catch(() => { if (!controller.signal.aborted) setListError(true); });
    return () => controller.abort();
  }, [year, revision]);

  async function save(action: () => Promise<unknown>, onSuccess?: () => void) {
    if (busy) return;
    setBusy(true);
    setSaveError('');
    try {
      await action();
      onSuccess?.();
      reload(value => value + 1);
    } catch (cause) {
      setSaveError(cause instanceof Error ? cause.message : '공휴일·휴무일 변경에 실패했습니다.');
    } finally {
      setBusy(false);
    }
  }

  return <div className="grid items-start gap-4 xl:grid-cols-[minmax(0,2fr)_minmax(260px,1fr)]">
    {saveError && <Alert className="xl:col-span-2" title={saveError} type="error" showIcon />}
    <Card title="공휴일·휴무일 목록">
      <div className="mb-4 flex flex-wrap gap-2">
        <Select aria-label="연도" value={year} onChange={setYear} options={Array.from({ length: 101 }, (_, index) => ({ value: 2000 + index, label: (2000 + index) + '년' }))} />
        <Select aria-label="출처" value={source} onChange={setSource} allowClear placeholder="전체 출처" options={[{ value: 'API', label: '공휴일 API' }, { value: 'MANUAL', label: '수동 등록' }]} />
        <Button loading={busy} onClick={() => void save(() => request(path + '/refresh', { method: 'POST', body: { year } }))}>공휴일 갱신</Button>
      </div>
      {listError ? <FeedbackState state="error" onRetry={() => reload(value => value + 1)} /> : <Table rowKey="id" loading={!rows} pagination={false} scroll={{ x: 460 }} dataSource={rows?.filter(row => !source || row.source === source)} columns={[
        { title: '날짜', dataIndex: 'date' },
        { title: '공휴일·휴무일', dataIndex: 'name' },
        { title: '출처', render: (_, row) => row.source === 'API' ? '공휴일 API' : '수동 등록' },
        { title: '관리', render: (_, row) => row.source === 'MANUAL' && <Button danger size="small" disabled={busy} onClick={() => setDeleting(row)}>삭제</Button> },
      ]} />}
    </Card>
    <Card title="휴무일 수동 등록">
      <Form form={form} layout="vertical" disabled={busy} onFinish={({ name, date }) => void save(
        () => request(path, { method: 'POST', body: { date, name: name.trim() } }),
        () => { form.resetFields(); setYear(Number(date.slice(0, 4))); setSource(undefined); },
      )}>
        <Form.Item name="name" label="휴무일명" rules={[{ required: true, whitespace: true, max: 200 }]}><Input maxLength={200} /></Form.Item>
        <Form.Item name="date" label="날짜" rules={[{ required: true, validator: (_, value) => validHolidayDate(value ?? '') ? Promise.resolve() : Promise.reject(new Error('2000~2100년의 올바른 날짜를 입력해 주세요.')) }]}><Input type="date" min="2000-01-01" max="2100-12-31" /></Form.Item>
        <Button type="primary" htmlType="submit" loading={busy}>휴무일 추가</Button>
      </Form>
    </Card>
    <Modal title="휴무일을 삭제하시겠습니까?" open={Boolean(deleting)} okText="삭제" cancelText="취소" confirmLoading={busy}
      onCancel={() => { if (!busy) setDeleting(undefined); }}
      onOk={() => { if (deleting) void save(() => request(path + '/' + encodeURIComponent(deleting.id), { method: 'DELETE' }), () => setDeleting(undefined)); }}>
      <p>{deleting?.date} · {deleting?.name}</p>
      {saveError && <Alert title={saveError} type="error" />}
    </Modal>
  </div>;
}
