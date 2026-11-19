import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Form, Input, Modal, Select, Table } from 'antd';
import { request } from '../features/auth/authApi.ts';
import { DocumentReader } from '../features/leader/LeaderDocuments.tsx';
import { leaderApi } from '../features/leader/leaderApi.ts';
import type { Page, Lookup } from '../features/leader/leaderApi.ts';
import type { LeaderDataSource } from '../features/leader/leaderData.ts';
import { leaderDocumentApi } from '../features/leader/leaderDocuments.ts';
import type { LeaderDocument } from '../features/leader/leaderDocuments.ts';
import { reportCard, reportTable } from './ReportLayout.tsx';
import { FeedbackState } from '../shared/design-system/index.ts';

type Fields = { title: string; typeId: string; effectiveDate: string };
const size = 6;

export function AdminDocuments({ source, businessId }: { source: LeaderDataSource; businessId?: string }) {
  const [page, setPage] = useState(1);
  const [query, setQuery] = useState('');
  const [data, setData] = useState<Page<LeaderDocument>>();
  const [loadError, setLoadError] = useState(false);
  const [checked, setChecked] = useState<string[]>([]);
  const [downloading, setDownloading] = useState(false);
  const [selected, setSelected] = useState<string>();
  const [revision, reload] = useState(0);
  const [upload, setUpload] = useState(false);
  const [file, setFile] = useState<File>();
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const [error, setError] = useState('');
  const [types, setTypes] = useState<Lookup[]>([]);
  const [typeError, setTypeError] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError(false);
    setData(undefined);
    source.documents(query, page, controller.signal)
      .then(result => { if (!controller.signal.aborted) setData(result); })
      .catch(() => { if (!controller.signal.aborted) setLoadError(true); });
    return () => controller.abort();
  }, [source, page, query, revision]);

  useEffect(() => {
    if (!upload || !businessId) return;
    const controller = new AbortController();
    setTypes([]);
    setTypeError(false);
    leaderApi.lookups('document-types', businessId, controller.signal)
      .then(result => { if (!controller.signal.aborted) setTypes(result.items.filter(item => item.active)); })
      .catch(() => { if (!controller.signal.aborted) setTypeError(true); });
    return () => controller.abort();
  }, [businessId, upload]);

  async function save(fields: Fields) {
    if (!businessId || lock.current) return;
    if (!file || file.type !== 'application/pdf' || file.size === 0 || file.size > 20 * 1024 * 1024) {
      setError('20MB 이하의 PDF 파일을 선택해 주세요.');
      return;
    }
    setError('');
    lock.current = true;
    setBusy(true);
    try {
      const body = new FormData();
      Object.entries({ ...fields, title: fields.title.trim(), businessId, sourceType: 'FILE' }).forEach(([key, value]) => body.set(key, value));
      body.set('file', file);
      await request('/admin/documents', { method: 'POST', body });
      setUpload(false);
      setFile(undefined);
      setPage(1);
      reload(value => value + 1);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'PDF를 업로드하지 못했습니다.');
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  async function download(row: LeaderDocument) {
    setError('');
    try {
      const url = URL.createObjectURL(await leaderDocumentApi.file(row.id));
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = row.fileName ?? row.title + '.pdf';
      anchor.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'PDF를 다운로드하지 못했습니다.');
    }
  }

  async function downloadChecked() {
    setDownloading(true);
    try {
      for (const row of data?.items ?? []) {
        if (checked.includes(row.id)) await download(row);
      }
    } finally { setDownloading(false); }
  }

  if (selected) return <DocumentReader key={selected} source={source} id={selected} onClose={() => setSelected(undefined)} />;

  return <div className="grid gap-4">
    {error && !upload && <Alert type="error" title={error} showIcon />}
    <header className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="m-0 text-[28px] leading-10 font-bold">가이드라인 PDF 문서 목록</h1><p className="mt-1 text-xs text-(--ds-secondary)">업무 가이드라인의 문서 버전과 갱신 정보를 확인합니다.</p></div>
      <Button type="primary" disabled={!businessId} onClick={() => { setError(''); setFile(undefined); setUpload(true); }}>PDF 업로드</Button>
    </header>
    <Card title="가이드라인 문서" extra={data ? '전체 ' + data.totalElements + '개' : undefined} className={reportCard}>
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
      <Input.Search aria-label="문서명 검색" placeholder="문서명 검색" className="max-w-96" allowClear onSearch={value => { setQuery(value.trim()); setPage(1); setChecked([]); }} />
        <Button disabled={!checked.length} loading={downloading} onClick={() => void downloadChecked()}>선택한 문서 다운로드</Button>
      </div>
      {loadError ? <FeedbackState state="error" onRetry={() => reload(value => value + 1)} /> : <Table className={reportTable} size="small" rowKey="id" rowSelection={{ selectedRowKeys: checked, onChange: keys => setChecked(keys.map(String)), getCheckboxProps: row => ({ disabled: !businessId || row.sourceType !== "FILE" || !row.fileName }) }} loading={!data} dataSource={data?.items}
        scroll={{ x: 610 }} pagination={{ current: page, pageSize: size, total: data?.totalElements, onChange: next => { setPage(next); setChecked([]); }, showSizeChanger: false }} columns={[
          { title: '문서명', render: (_, row) => <><strong>{row.title}</strong><div className="text-xs text-(--ds-secondary)">{row.sourceType === 'FILE' ? 'PDF' : '외부 링크'}{row.pageCount ? ' · ' + row.pageCount + '쪽' : ''}</div></> },
          { title: '버전', dataIndex: 'version' },
          { title: '시행일', dataIndex: 'effectiveDate' },
          { title: '열기', render: (_, row) => <div className="flex flex-wrap gap-2">
            <Button size="small" onClick={() => setSelected(row.id)}>문서 열기</Button>
            {businessId && row.sourceType === 'FILE' && row.fileName && <Button size="small" onClick={() => void download(row)}>다운로드</Button>}
          </div> },
        ]} />}
    </Card>
    <Modal title="PDF 업로드" open={upload} destroyOnHidden footer={null} onCancel={() => { if (!busy) setUpload(false); }}>
      <Form<Fields> layout="vertical" onFinish={save} disabled={busy}>
        {error && <Alert className="mb-4" title={error} type="error" showIcon />}
        {typeError && <Alert className="mb-4" title="문서 유형을 불러오지 못했습니다. 업로드 창을 다시 열어 주세요." type="error" showIcon />}
        <Form.Item name="title" label="문서명" rules={[{ required: true, whitespace: true, max: 200 }]}><Input maxLength={200} /></Form.Item>
        <Form.Item name="typeId" label="문서 유형" rules={[{ required: true }]}><Select options={types.map(item => ({ value: item.id, label: item.name }))} /></Form.Item>
        <Form.Item name="effectiveDate" label="시행일" rules={[{ required: true }]}><Input type="date" /></Form.Item>
        <Form.Item label="PDF 파일" htmlFor="admin-pdf-file" required><input id="admin-pdf-file" type="file" accept="application/pdf" disabled={busy} onChange={event => setFile(event.currentTarget.files?.[0])} /></Form.Item>
        <Button type="primary" htmlType="submit" loading={busy} disabled={!types.length}>업로드</Button>
      </Form>
    </Modal>
  </div>;
}
