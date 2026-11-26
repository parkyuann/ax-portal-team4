import { useEffect, useState } from 'react';
import { Alert, Button, Form, Input, Modal, Select, Tag } from 'antd';
import { editionLabels } from './documentApi.ts';
import type { DocumentEditionState, LeaderDocument } from './documentApi.ts';
import { request } from '../../shared/api/http.ts';
import { queryString, type Page } from '../../shared/api/page.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

type Edition = { documentId: string; title: string; effectiveDate: string; state: DocumentEditionState };
type Family = { key: string; name: string; version: number; editions: Edition[] };
type Fields = { key: string; name: string; documentIds: string[] };

const emptyFields = { key: '', name: '', documentIds: [] };
const path = '/admin/document-editions';

function EditionDialog({
  businessId,
  onClose,
  onChanged,
}: {
  businessId: string;
  onClose: () => void;
  onChanged: () => void;
}) {
  const [form] = Form.useForm<Fields>();
  const [familyKey, setFamilyKey] = useState('');
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const families = useAsyncLoad(
    (signal) => request<Family[]>(path + '?' + queryString({ businessId }), { signal }),
    [businessId],
  );
  const documents = useAsyncLoad(
    (signal) =>
      request<Page<LeaderDocument>>('/documents?' + queryString({ businessId, q: query, page: 1, size: 100 }), {
        signal,
      }),
    [businessId, query],
  );
  const family = families.data?.find((item) => item.key === familyKey);
  const existing = family?.editions ?? [];
  const linked = new Set(existing.map((item) => item.documentId));
  const otherLinks = new Set(
    (families.data ?? [])
      .filter((item) => item.key !== familyKey)
      .flatMap((item) => item.editions.map((edition) => edition.documentId)),
  );
  const available = (documents.data?.items ?? []).filter(
    (doc) => doc.sourceType === 'FILE' && !doc.fileRemovedAt && !linked.has(doc.id) && !otherLinks.has(doc.id),
  );
  const options = [
    ...existing.map((item) => ({
      value: item.documentId,
      label: `${item.title} · ${item.effectiveDate}`,
      disabled: true,
    })),
    ...available.map((doc) => ({ value: doc.id, label: `${doc.title} · ${doc.effectiveDate}` })),
  ];

  useEffect(() => {
    const timer = setTimeout(() => setQuery(search.trim()), 200);
    return () => clearTimeout(timer);
  }, [search]);

  function changeFamily(key: string) {
    setFamilyKey(key);
    setError('');
    const chosen = families.data?.find((item) => item.key === key);
    form.setFieldsValue(
      chosen
        ? { key: chosen.key, name: chosen.name, documentIds: chosen.editions.map((item) => item.documentId) }
        : emptyFields,
    );
  }

  async function save(fields: Fields) {
    if (saving) return;
    setSaving(true);
    setError('');
    try {
      await request(path, {
        method: 'PUT',
        body: {
          businessId,
          key: fields.key.trim(),
          name: fields.name.trim(),
          documentIds: fields.documentIds,
          version: family?.version ?? 0,
        },
      });
      onChanged();
      onClose();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '문서 판을 연결하지 못했습니다.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open
      title="문서 판 연결"
      okText="저장"
      cancelText="취소"
      confirmLoading={saving}
      okButtonProps={{ disabled: !families.data }}
      closable={!saving}
      keyboard={!saving}
      cancelButtonProps={{ disabled: saving }}
      mask={{ closable: !saving }}
      onCancel={onClose}
      onOk={() => form.submit()}
    >
      <AsyncLoadState {...families} />
      {families.data && (
        <>
          <label className="mb-3 grid gap-1">
            문서 묶음
            <Select
              aria-label="문서 묶음"
              disabled={saving}
              value={familyKey}
              onChange={changeFamily}
              options={[
                { value: '', label: '새 문서 묶음' },
                ...families.data.map((item) => ({ value: item.key, label: item.name })),
              ]}
            />
          </label>
          {existing.length > 0 && (
            <ul aria-label="연결된 판" className="my-3 grid gap-1 pl-5">
              {existing.map((item) => (
                <li key={item.documentId}>
                  {item.title} · {item.effectiveDate} <Tag>{editionLabels[item.state]}</Tag>
                </li>
              ))}
            </ul>
          )}
          {error && <Alert type="error" showIcon title={error} className="mb-3" />}
          <Form<Fields> form={form} layout="vertical" initialValues={emptyFields} onFinish={save} disabled={saving}>
            <Form.Item
              name="key"
              label="묶음 키"
              rules={[
                {
                  required: true,
                  pattern: /^[\w-]{1,100}$/,
                  message: '영문, 숫자, 밑줄 또는 하이픈을 100자까지 입력해 주세요.',
                },
              ]}
            >
              <Input disabled={!!family} maxLength={100} />
            </Form.Item>
            <Form.Item
              name="name"
              label="묶음 이름"
              rules={[{ required: true, whitespace: true, max: 200, message: '이름을 입력해 주세요.' }]}
            >
              <Input maxLength={200} />
            </Form.Item>
            <Form.Item
              name="documentIds"
              label="문서 판"
              extra="새 판의 PDF를 먼저 등록한 뒤, 여기에서 기존 판과 연결하세요."
              rules={[{ type: 'array', required: true, min: 1, message: '연결할 PDF를 선택해 주세요.' }]}
              getValueFromEvent={(values: string[]) => [...new Set([...linked, ...values])]}
            >
              <Select
                mode="multiple"
                maxCount={100}
                options={options}
                placeholder="PDF 이름으로 검색"
                showSearch={{ filterOption: false, onSearch: setSearch }}
                loading={documents.loading}
                notFoundContent={documents.error ? '문서를 불러오지 못했습니다.' : '연결할 PDF가 없습니다.'}
              />
            </Form.Item>
          </Form>
        </>
      )}
    </Modal>
  );
}

export function DocumentEditionManager({ businessId, onChanged }: { businessId: string; onChanged: () => void }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button onClick={() => setOpen(true)}>문서 판 연결</Button>
      {open && <EditionDialog businessId={businessId} onChanged={onChanged} onClose={() => setOpen(false)} />}
    </>
  );
}
