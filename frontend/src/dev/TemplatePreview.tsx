import { readConfiguration, readConfigurationTemplates, writeConfigurationTemplates } from './configurationStore.ts';
import { request } from '../features/auth/authApi.ts';
import { leaderApi, queryString } from '../features/leader/leaderApi.ts';
import type { Page } from '../features/leader/leaderApi.ts';
import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Descriptions, Form, Input, InputNumber, Modal, Select, Switch, Table, Tag } from 'antd';
import { CalendarDatePicker, FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { baseLabels, type Template, type TemplateFields, templateRevisions } from './templateVersions.ts';
import { reportCard, reportTable } from './ReportLayout.tsx';
import { TemplateVersionPreview } from './TemplateVersionPreview.tsx';

const defaults: TemplateFields = {
  key: '', name: '', stage: '', areaId: '', base: 'START', offset: 0, needsReview: false, active: true,
};
const required = { required: true, whitespace: true, message: '값을 입력해 주세요.' };
const offsetRule = { type: 'integer' as const, min: -3660, max: 3660, message: '-3660~3660 사이의 정수를 입력해 주세요.' };

export function TemplatePreview({ businessId, live = false }: { businessId: string; live?: boolean }) {
  const [initial] = useState(() => {
    if (live) return { rows: [] as Template[], areas: [] as { value: string; label: string }[], error: '' };
    try {
      const state = readConfiguration(sessionStorage);
      return { rows: state.templates[businessId], areas: state.lists[businessId].filter(row => row.type === 'area').map(row => ({ value: row.key, label: row.name })), error: '' };
    } catch {
      return { rows: [] as Template[], areas: [] as { value: string; label: string }[], error: '설정 저장소를 읽지 못했습니다. 기존 데이터는 보존했습니다.' };
    }
  });
  const [areas, setAreas] = useState(initial.areas);
  const [loading, setLoading] = useState(live);
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [saving, setSaving] = useState(false);
  const lock = useRef(false);
  const path = '/admin/templates';
  const [rows, setRows] = useState<Template[]>(initial.rows);
  const { scenario: previewScenario, retry: retryPreview } = usePreviewLoadState('listState');
  const scenario = live ? loadError ? 'error' : loading ? 'loading' : 'ready' : previewScenario;
  const retry = live ? () => reload(value => value + 1) : retryPreview;

  useEffect(() => {
    if (!live) return;
    const controller = new AbortController();
    setLoading(true);
    setLoadError(false);
    async function load() {
      const filters = { businessId, size: 100 };
      const [first, lookup] = await Promise.all([
        request<Page<Template>>(path + '?' + queryString({ ...filters, page: 1 }), { signal: controller.signal }),
        leaderApi.lookups('areas', businessId, controller.signal),
      ]);
      const items = [...first.items];
      for (let page = 2; page <= first.totalPages; page += 1) {
        const result = await request<Page<Template>>(path + '?' + queryString({ ...filters, page }), { signal: controller.signal });
        items.push(...result.items);
      }
      if (controller.signal.aborted) return;
      setRows(items);
      setAreas(lookup.items.filter(area => area.active).map(area => ({ value: area.id, label: area.name })));
      setLoading(false);
    }
    void load().catch(() => { if (!controller.signal.aborted) { setLoading(false); setLoadError(true); } });
    return () => controller.abort();
  }, [businessId, live, revision]);

  const [screen, setScreen] = useState<'list' | 'detail' | 'create' | 'edit' | 'versions'>('list');
  const [selectedId, setSelectedId] = useState('');
  const [stageFilter, setStageFilter] = useState<string>();
  const [areaFilter, setAreaFilter] = useState<string>();
  const [reviewFilter, setReviewFilter] = useState<boolean>();
  const [query, setQuery] = useState('');
  const [notice, setNotice] = useState('');
  const [saveError, setSaveError] = useState('');
  const [failOnce, setFailOnce] = useState(() => new URLSearchParams(location.search).get('templateSave') === 'error');
  const [form] = Form.useForm<TemplateFields>();
  const base = Form.useWatch('base', form);
  const offset = Form.useWatch('offset', form);
  const [previewDate, setPreviewDate] = useState<Parameters<NonNullable<React.ComponentProps<typeof CalendarDatePicker>['onChange']>>[0]>(null);
  const selected = rows.find(row => row.id === selectedId);
  const editing = screen === 'edit';
  const versionTarget = selected ?? rows[0];
  useEffect(() => {
    if (screen === 'create' || screen === 'edit') form.resetFields();
  }, [screen, form, selectedId]);
  const visible = (scenario === 'empty' ? [] : rows).filter(row =>
    (row.name + ' ' + row.key).toLowerCase().includes(query.trim().toLowerCase())
    && (!stageFilter || row.stage === stageFilter) && (!areaFilter || row.areaId === areaFilter)
    && (reviewFilter === undefined || row.needsReview === reviewFilter));

  function openForm(next: 'create' | 'edit') {
    setSaveError('');
    setNotice('');
    setPreviewDate(null);
    setScreen(next);
  }

  async function save(values: TemplateFields) {
    if (lock.current) return;
    setSaveError('');
    const key = selected && editing ? selected.key : values.key.trim();
    if (!editing && rows.some(row => row.key === key)) {
      form.setFields([{ name: 'key', errors: ['같은 사업에서 이미 사용하는 키입니다.'] }]);
      return;
    }
    if (live) {
      lock.current = true;
      setSaving(true);
      try {
        const { key: _key, ...fields } = values;
        const normalized = {
          ...fields, name: values.name.trim(), stage: values.stage.trim(),
          offset: values.base === 'ALWAYS' ? 0 : values.offset,
          offsetLong: values.base === 'ALWAYS' ? null : values.offsetLong ?? null,
          offsetShort: values.base === 'ALWAYS' ? null : values.offsetShort ?? null,
        };
        const updated = await request<Template>(editing && selected ? path + '/' + encodeURIComponent(selected.id) : path, {
          method: editing && selected ? 'PATCH' : 'POST',
          body: editing && selected ? { ...normalized, version: selected.version } : { ...normalized, key, businessId },
        });
        setRows(current => editing ? current.map(item => item.id === updated.id ? updated : item) : [...current, updated]);
        setSelectedId(updated.id);
        setNotice('템플릿을 저장했습니다.');
        setScreen(editing ? 'detail' : 'list');
      } catch (cause) {
        setSaveError(cause instanceof Error ? cause.message : '템플릿을 저장하지 못했습니다.');
      } finally {
        lock.current = false;
        setSaving(false);
      }
      return;
    }
    if (failOnce) {
      setFailOnce(false);
      setSaveError('템플릿을 저장하지 못했습니다. 입력 내용을 확인하고 다시 저장해 주세요.');
      return;
    }
    const updated: Template = {
      ...values, key, name: values.name.trim(), stage: values.stage.trim(),
      offset: values.base === 'ALWAYS' ? 0 : values.offset,
      offsetLong: values.base === 'ALWAYS' ? null : values.offsetLong ?? null,
      offsetShort: values.base === 'ALWAYS' ? null : values.offsetShort ?? null,
      id: editing && selected ? selected.id : crypto.randomUUID(),
      version: editing && selected ? selected.version + 1 : 1,
      revisions: editing && selected ? templateRevisions(selected) : [],
    };
    const next = editing ? rows.map(row => row.id === updated.id ? updated : row) : [...rows, updated];
    try {
      writeConfigurationTemplates(sessionStorage, businessId, next);
      setRows(readConfigurationTemplates(sessionStorage, businessId));
      setSelectedId(updated.id);
      setNotice('저장한 템플릿을 다시 조회했습니다.');
      setScreen(editing ? 'detail' : 'list');
      if (scenario === 'empty') retry();
    } catch {
      setSaveError('목업 저장소에 저장하지 못했습니다. 다시 시도해 주세요.');
    }
  }

  if (initial.error) return <Card><FeedbackState state="error" title={initial.error} onRetry={() => location.reload()} /></Card>;
  if (screen === 'versions' && selected) return <TemplateVersionPreview key={selected.id} template={selected} businessId={businessId} policy={{ statuses: ['ONGOING', 'UPCOMING'] }} onBack={() => setScreen('detail')} />;

  const templateForm = screen === 'create' || editing ? <>
    {editing && <div className="mb-5 grid gap-3"><div><Button type="text" onClick={() => setScreen(editing ? 'detail' : 'list')} aria-label="이전 화면">←</Button></div><h2 className="m-0 text-xl font-bold">템플릿 수정</h2></div>}
    {saveError && <Alert className="mb-4" type="error" showIcon title={saveError} />}
    <Form key={screen} form={form} layout="vertical" initialValues={editing ? selected : defaults} disabled={saving} onFinish={save}>
      <section className="mb-4">
        <h3 className="mb-3 font-bold">1. 기본 식별 정보</h3>
        <div className="grid gap-x-4 sm:grid-cols-2 lg:grid-cols-3">
          <Form.Item name="key" label="템플릿 코드" rules={[required]}><Input disabled={editing} /></Form.Item>
          <Form.Item name="name" label="할 일 명칭" rules={[required]}><Input /></Form.Item>
          <Form.Item name="stage" label="진행 단계" rules={[required, { max: 100 }]}><Input maxLength={100} /></Form.Item>
          <Form.Item name="areaId" label="담당 영역" rules={[{ required: true, message: '담당 영역을 선택해 주세요.' }]}><Select options={areas} /></Form.Item>
          <Form.Item name="tags" label="분류 태그" className="lg:col-span-2"><Select mode="tags" placeholder="태그 입력 후 Enter" /></Form.Item>
        </div>
      </section>
      <section className="mb-4">
        <h3 className="mb-3 font-bold">2. 마감일 연산 규칙</h3>
        <div className="grid gap-x-4 sm:grid-cols-2 lg:grid-cols-4">
          <Form.Item name="base" label="연산 기준일" rules={[{ required: true }]}>
            <Select options={Object.entries(baseLabels).map(([value, label]) => ({ value, label }))} />
          </Form.Item>
          {base !== 'ALWAYS' && <>
            <Form.Item name="offset" label="기본 오프셋(일)" rules={[{ required: true }, offsetRule]}><InputNumber className="w-full" /></Form.Item>
            <Form.Item name="offsetLong" label="장기 과정 예외(일)" rules={[offsetRule]}><InputNumber className="w-full" /></Form.Item>
            <Form.Item name="offsetShort" label="단기 과정 예외(일)" rules={[offsetRule]}><InputNumber className="w-full" /></Form.Item>
          </>}
        </div>
        <details className="mb-5 text-xs text-(--ds-secondary)">
          <summary className="cursor-pointer">마감일 미리보기</summary>
          {base === 'ALWAYS' ? <p>마감일 없음</p> : <>
            <CalendarDatePicker aria-label="예시 기준일" className="mt-2" value={previewDate} onChange={setPreviewDate} />
            {previewDate && !Array.isArray(previewDate) && Number.isInteger(offset) && Math.abs(offset) <= 3660 &&
              <p className="mt-3">원계산일 {previewDate.add(offset, 'day').format('YYYY-MM-DD')}</p>}
          </>}
        </details>
      </section>
      <section className="mb-4">
        <h3 className="mb-3 font-bold">3. 수행 및 외부 연동</h3>
        <div className="grid gap-x-4 sm:grid-cols-2 lg:grid-cols-3">
          <Form.Item name="performer" label="수행 주체" rules={[{ max: 200 }]}><Input maxLength={200} /></Form.Item>
          <Form.Item name="system" label="연동 시스템" rules={[{ max: 200 }]}><Input maxLength={200} /></Form.Item>
          {!live && <Form.Item name="documentId" label="연결 문서"><Select allowClear options={[{ value: 'document-1', label: '예시 문서 1' }]} /></Form.Item>}
        </div>
      </section>
      <section>
        <h3 className="mb-3 font-bold">4. 결재(확인) 설정</h3>
        <div className="flex flex-wrap gap-6">
          <Form.Item name="needsReview" label="리더 확인 필요" valuePropName="checked"><Switch /></Form.Item>
          <Form.Item name="active" label="사용 중" valuePropName="checked"><Switch /></Form.Item>
        </div>
      </section>
      <p className="rounded-md bg-(--ds-brandTint) px-3 py-2 text-xs">저장 내용은 신규 개설 과정부터 적용됩니다.</p>
      <div className="mt-4 flex justify-end gap-2">
        <Button onClick={() => setScreen(editing ? 'detail' : 'list')}>취소</Button>
        <Button type="primary" htmlType="submit" loading={saving}>저장</Button>
      </div>
    </Form>
  </> : null;

  if (editing) return <Card className={reportCard + " mx-auto w-full max-w-[1165px]"}>{templateForm}</Card>;

  if (screen === 'detail' && selected) return <div className="grid gap-4">
    {notice && <Alert type="success" showIcon title={notice} />}
    <Card title={selected.name} extra={<div className="flex gap-2">
      <Button onClick={() => { setScreen('list'); setNotice(''); }}>목록으로</Button>
      <Button disabled={live} title={live ? '버전 이력 API 미제공' : undefined} onClick={() => setScreen('versions')}>버전 비교·일괄 반영</Button>
      <Button type="primary" onClick={() => openForm('edit')}>수정</Button>
    </div>}>
      <Descriptions bordered column={{ xs: 1, sm: 2 }} items={[
        { key: 'key', label: '템플릿 키', children: selected.key },
        { key: 'version', label: '버전', children: selected.version },
        { key: 'stage', label: '단계', children: selected.stage },
        { key: 'area', label: '담당 영역', children: areas.find(area => area.value === selected.areaId)?.label },
        { key: 'base', label: '기준일', children: baseLabels[selected.base] },
        { key: 'offset', label: '오프셋(일)', children: selected.offset },
        { key: 'long', label: '장기 과정 오프셋', children: selected.offsetLong ?? '기본값 사용' },
        { key: 'short', label: '단기 과정 오프셋', children: selected.offsetShort ?? '기본값 사용' },
        { key: 'review', label: '리더 확인', children: selected.needsReview ? '필요' : '선택 안 함' },
        { key: 'active', label: '상태', children: selected.active ? '사용 중' : '보관' },
        { key: 'tags', label: '태그', children: selected.tags?.join(', ') || '—' },
        { key: 'performer', label: '수행자', children: selected.performer || '—' },
        { key: 'system', label: '시스템', children: selected.system || '—' },
        { key: 'document', label: '참고 문서', children: selected.documentId ? live ? selected.documentId : '예시 문서 1' : '—' },
      ]} />
    </Card>
  </div>;

  if (scenario === 'loading' || scenario === 'error') return <Card>
    <FeedbackState state={scenario} title={scenario === 'error' ? '템플릿을 불러오지 못했습니다.' : undefined} onRetry={retry} />
  </Card>;

  return <>
  {notice && <Alert className="mb-4" type="success" showIcon title={notice} />}
  <Card title="목록" className={reportCard}>
    <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div className="flex flex-wrap items-center gap-2">
        <Input.Search className="max-w-64" placeholder="할 일 명칭 또는 코드 검색" aria-label="할 일 명칭 또는 코드 검색"
          allowClear value={query} onChange={event => setQuery(event.target.value)} />
        <Select aria-label="진행 단계" className="min-w-26" placeholder="단계 전체" allowClear value={stageFilter}
          options={[...new Set(rows.map(row => row.stage))].map(value => ({ value, label: value }))} onChange={setStageFilter} />
        <Select aria-label="영역" className="min-w-26" placeholder="영역 전체" allowClear value={areaFilter} options={areas} onChange={setAreaFilter} />
        <Select aria-label="리더 확인" className="min-w-26" placeholder="리더확인" allowClear value={reviewFilter}
          options={[{ value: true, label: '필요' }, { value: false, label: '불필요' }]} onChange={setReviewFilter} />
      </div>
      <div className="flex flex-wrap gap-2">
        <Button disabled={live || !versionTarget} title={live ? '버전 이력 API가 제공되지 않습니다.' : undefined} onClick={() => { if (versionTarget) { setSelectedId(versionTarget.id); setScreen('versions'); } }}>버전 이력 관리</Button>
        <Button type="primary" onClick={() => openForm('create')}>＋ 템플릿 추가</Button>
      </div>
    </div>
    <Table className={reportTable} size="small" rowKey="id" dataSource={visible} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 1250 }}
      locale={{ emptyText: <FeedbackState state="empty" title="표시할 템플릿이 없습니다." /> }}
      columns={[
        { title: '코드', dataIndex: 'key', render: code => <strong>{code}</strong> },
        { title: '명칭', render: (_, row) => <button type="button" className="border-0 bg-transparent p-0 text-left text-(--ds-text) hover:underline" onClick={() => { setSelectedId(row.id); setScreen('detail'); }}>{row.name}</button> },
        { title: '단계', render: (_, row) => <Tag>{row.stage}</Tag> },
        { title: '영역', render: (_, row) => areas.find(area => area.value === row.areaId)?.label ?? '—' },
        { title: '태그', render: (_, row) => row.tags?.map(tag => <Tag key={tag}>{tag}</Tag>) ?? '—' },
        { title: '마감 기준(기본)', render: (_, row) => baseLabels[row.base] + (row.base === 'ALWAYS' ? '' : ' ' + (row.offset >= 0 ? '+' : '') + row.offset + '일') },
        { title: '길이별 보정', render: (_, row) => [row.offsetLong != null ? '장기 ' + row.offsetLong + '일' : '', row.offsetShort != null ? '단기 ' + row.offsetShort + '일' : ''].filter(Boolean).join(' · ') || '—' },
        { title: '수행', dataIndex: 'performer', render: value => value || '—' },
        { title: '시스템', dataIndex: 'system', render: value => value || '—' },
        { title: '연결 문서', render: (_, row) => row.documentId || '—' },
        { title: '리더확인', render: (_, row) => row.needsReview ? 'Y' : 'N' },
        { title: '관리', render: (_, row) => <div className="flex flex-wrap items-center"><Button type="link" onClick={() => { setSelectedId(row.id); openForm('edit'); }}>편집 ›</Button>{!live && <Button type="link" onClick={() => { setSelectedId(row.id); setScreen('versions'); }}>버전 비교·일괄 반영</Button>}</div> },
      ]} />
  </Card>
  <Modal title="템플릿 추가" open={screen === 'create'} centered width={1000} footer={null} destroyOnHidden
    closable={!saving} keyboard={!saving} mask={{ closable: !saving }}
    styles={{ body: { maxHeight: '70dvh', overflowY: 'auto' } }}
    onCancel={() => { if (!saving) setScreen('list'); }}>
    {screen === 'create' && templateForm}
  </Modal>
  </>;
}
