import { readConfiguration, readConfigurationTemplates, writeConfigurationTemplates } from './configurationStore.ts';
import { useState } from 'react';
import { Alert, Button, Card, Descriptions, Form, Input, InputNumber, Select, Statistic, Switch, Table, Tag } from 'antd';
import { CalendarDatePicker, FeedbackState } from '../shared/design-system/index.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import { baseLabels, type Template, type TemplateFields, templateRevisions } from './templateVersions.ts';
import { TemplateVersionPreview } from './TemplateVersionPreview.tsx';

const defaults: TemplateFields = {
  key: '', name: '', stage: '', areaId: '', base: 'START', offset: 0, needsReview: false, active: true,
};
const required = { required: true, whitespace: true, message: '값을 입력해 주세요.' };
const offsetRule = { type: 'integer' as const, min: -3660, max: 3660, message: '-3660~3660 사이의 정수를 입력해 주세요.' };

export function TemplatePreview({ businessId }: { businessId: string }) {
  const [initial] = useState(() => {
    try {
      const state = readConfiguration(sessionStorage);
      return { rows: state.templates[businessId], areas: state.lists[businessId].filter(row => row.type === 'area').map(row => ({ value: row.key, label: row.name })), error: '' };
    } catch {
      return { rows: [] as Template[], areas: [] as { value: string; label: string }[], error: '설정 저장소를 읽지 못했습니다. 기존 데이터는 보존했습니다.' };
    }
  });
  const areas = initial.areas;
  const [rows, setRows] = useState<Template[]>(initial.rows);
  const { scenario, retry } = usePreviewLoadState('listState');
  const [screen, setScreen] = useState<'list' | 'detail' | 'create' | 'edit' | 'versions'>('list');
  const [selectedId, setSelectedId] = useState('');
  const [query, setQuery] = useState('');
  const [active, setActive] = useState<boolean>();
  const [monthly, setMonthly] = useState<boolean>();
  const [notice, setNotice] = useState('');
  const [saveError, setSaveError] = useState('');
  const [failOnce, setFailOnce] = useState(() => new URLSearchParams(location.search).get('templateSave') === 'error');
  const [form] = Form.useForm<TemplateFields>();
  const base = Form.useWatch('base', form);
  const offset = Form.useWatch('offset', form);
  const [previewDate, setPreviewDate] = useState<Parameters<NonNullable<React.ComponentProps<typeof CalendarDatePicker>['onChange']>>[0]>(null);
  const selected = rows.find(row => row.id === selectedId);
  const editing = screen === 'edit';
  const visible = (scenario === 'empty' ? [] : rows).filter(row =>
    row.name.toLowerCase().includes(query.trim().toLowerCase()) && (active === undefined || active === row.active)
    && (monthly === undefined || monthly === (row.base === 'CYCLE_END')));

  function openForm(next: 'create' | 'edit') {
    setSaveError('');
    setNotice('');
    setPreviewDate(null);
    setScreen(next);
  }

  function save(values: TemplateFields) {
    setSaveError('');
    const key = selected && editing ? selected.key : values.key.trim();
    if (!editing && rows.some(row => row.key === key)) {
      form.setFields([{ name: 'key', errors: ['같은 사업에서 이미 사용하는 키입니다.'] }]);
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
      setScreen('detail');
      if (scenario === 'empty') retry();
    } catch {
      setSaveError('목업 저장소에 저장하지 못했습니다. 다시 시도해 주세요.');
    }
  }

  if (initial.error) return <Card><FeedbackState state="error" title={initial.error} onRetry={() => location.reload()} /></Card>;
  if (screen === 'versions' && selected) return <TemplateVersionPreview key={selected.id} template={selected} businessId={businessId} policy={{ statuses: ['ONGOING', 'UPCOMING'] }} onBack={() => setScreen('detail')} />;

  if (screen === 'create' || editing) return <div className="grid gap-4">
    <Alert type="info" showIcon title="변경 사항은 이후 등록하는 과정부터 적용됩니다." />
    {saveError && <Alert type="error" showIcon title={saveError} />}
    <Form key={screen} form={form} clearOnDestroy layout="vertical" initialValues={editing ? selected : defaults} onFinish={save}>
      <div className="grid items-start gap-4 min-[1051px]:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <div className="grid gap-4">
          <Card title={editing ? '템플릿 편집' : '템플릿 만들기'}>
            <Form.Item name="key" label="템플릿 키" rules={[required]}><Input disabled={editing} /></Form.Item>
            <Form.Item name="name" label="할 일명" rules={[required]}><Input /></Form.Item>
            <Form.Item name="stage" label="단계" rules={[required, { max: 100 }]}><Input maxLength={100} /></Form.Item>
            <Form.Item name="areaId" label="담당 영역" rules={[{ required: true, message: '담당 영역을 선택해 주세요.' }]}><Select options={areas} /></Form.Item>
            <Form.Item name="needsReview" label="리더 확인 필요" valuePropName="checked"><Switch /></Form.Item>
            <Form.Item name="active" label="사용 중" valuePropName="checked"><Switch /></Form.Item>
            <Form.Item name="tags" label="태그"><Select mode="tags" /></Form.Item>
            <Form.Item name="performer" label="수행자" rules={[{ max: 200 }]}><Input maxLength={200} /></Form.Item>
            <Form.Item name="system" label="시스템" rules={[{ max: 200 }]}><Input maxLength={200} /></Form.Item>
            <Form.Item name="documentId" label="참고 문서"><Select allowClear options={[{ value: 'document-1', label: '예시 문서 1' }]} /></Form.Item>
          </Card>
          <Card title="기준일 · 오프셋">
            <Form.Item name="base" label="기준일" rules={[{ required: true }]}>
              <Select options={Object.entries(baseLabels).map(([value, label]) => ({ value, label }))} />
            </Form.Item>
            {base !== 'ALWAYS' && <>
              <Form.Item name="offset" label="기본 오프셋(일)" rules={[{ required: true }, offsetRule]}><InputNumber className="w-full" /></Form.Item>
              <Form.Item name="offsetLong" label="장기 과정 오프셋(일)" rules={[offsetRule]}><InputNumber className="w-full" /></Form.Item>
              <Form.Item name="offsetShort" label="단기 과정 오프셋(일)" rules={[offsetRule]}><InputNumber className="w-full" /></Form.Item>
            </>}
            <p className="ds-muted">{base === 'CYCLE_END' ? '과정 시작일부터 계산한 월 주기마다 할 일을 생성합니다.' : '주말·공휴일에 해당하는 마감은 직전 영업일로 당겨집니다.'}</p>
          </Card>
        </div>
        <Card title="마감일 미리보기">
          {base === 'ALWAYS' ? <p>마감일 없음</p> : <>
            <label htmlFor="template-preview-date">예시 기준일</label>
            <CalendarDatePicker id="template-preview-date" className="mt-2 w-full" value={previewDate} onChange={setPreviewDate} />
            {previewDate && !Array.isArray(previewDate) && Number.isInteger(offset) && Math.abs(offset) <= 3660 &&
              <p className="mt-3">원계산일 {previewDate.add(offset, 'day').format('YYYY-MM-DD')}</p>}
            <p className="ds-muted">공휴일·휴무일을 반영하기 전 날짜입니다.</p>
          </>}
        </Card>
      </div>
      <div className="mt-4 flex justify-end gap-2">
        <Button onClick={() => setScreen(editing ? 'detail' : 'list')}>취소</Button>
        <Button type="primary" htmlType="submit">저장</Button>
      </div>
    </Form>
  </div>;

  if (screen === 'detail' && selected) return <div className="grid gap-4">
    {notice && <Alert type="success" showIcon title={notice} />}
    <Card title={selected.name} extra={<div className="flex gap-2">
      <Button onClick={() => { setScreen('list'); setNotice(''); }}>목록으로</Button>
      <Button onClick={() => setScreen('versions')}>버전 비교·일괄 반영</Button>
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
        { key: 'document', label: '참고 문서', children: selected.documentId ? '예시 문서 1' : '—' },
      ]} />
    </Card>
  </div>;

  if (scenario === 'loading' || scenario === 'error') return <Card>
    <FeedbackState state={scenario} title={scenario === 'error' ? '템플릿을 불러오지 못했습니다.' : undefined} onRetry={retry} />
  </Card>;

  return <div className="grid gap-4">
    <div className="grid grid-cols-2 gap-4">
      <Card><Statistic title="전체 템플릿" value={scenario === 'empty' ? 0 : rows.length} /></Card>
      <Card><Statistic title="사용 중" value={scenario === 'empty' ? 0 : rows.filter(row => row.active).length} /></Card>
    </div>
    <Alert showIcon type="info" title="템플릿 변경은 이후 등록하는 과정부터 적용됩니다." />
    <Card title="템플릿" extra={<Button type="primary" onClick={() => openForm('create')}>+ 템플릿 만들기</Button>}>
      <div className="mb-4 flex flex-wrap gap-2">
        <Input.Search className="max-w-64" placeholder="템플릿명 검색" aria-label="템플릿명 검색" allowClear value={query} onChange={event => setQuery(event.target.value)} />
        <Select aria-label="템플릿 상태" className="min-w-32" placeholder="전체 상태" allowClear value={active} onChange={setActive}
          options={[{ value: true, label: '사용 중' }, { value: false, label: '보관' }]} />
        <Select aria-label="반복 유형" className="min-w-36" placeholder="전체 반복 유형" allowClear value={monthly} onChange={setMonthly}
          options={[{ value: true, label: '월 반복' }, { value: false, label: '단건' }]} />
      </div>
      <Table rowKey="id" dataSource={visible} pagination={{ pageSize: 10 }} scroll={{ x: 620 }}
        locale={{ emptyText: <FeedbackState state="empty" title="표시할 템플릿이 없습니다." /> }}
        columns={[
          { title: '템플릿명', dataIndex: 'name' },
          { title: '버전', dataIndex: 'version' },
          { title: '기준일', render: (_, row) => baseLabels[row.base] },
          { title: '상태', render: (_, row) => <Tag color={row.active ? 'green' : undefined}>{row.active ? '사용 중' : '보관'}</Tag> },
          { title: '관리', render: (_, row) => <div className="flex gap-2"><Button type="link" onClick={() => { setSelectedId(row.id); setScreen('detail'); }}>상세 보기</Button><Button type="link" onClick={() => { setSelectedId(row.id); setScreen('versions'); }}>버전 비교·일괄 반영</Button></div> },
        ]} />
    </Card>
  </div>;
}
