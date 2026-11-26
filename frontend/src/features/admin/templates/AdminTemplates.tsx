import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Descriptions, Form, Input, InputNumber, Modal, Pagination, Select, Switch } from 'antd';
import { CalendarDatePicker, FeedbackState, StatusTag } from '../../../shared/design-system/index.ts';
import { baseLabels, type Template, type TemplateFields } from '../../courses/templateVersions.ts';
import { reportCard } from '../reports/ReportLayout.tsx';
import { TemplateHistory } from './TemplateHistory.tsx';
import searchIcon from './assets/search.svg';
import historyIcon from './assets/history.svg';
import uploadIcon from './assets/upload.svg';
import downIcon from './assets/down.svg';
import addIcon from './assets/add.svg';
import editIcon from './assets/edit.svg';
import previousIcon from './assets/previous.svg';
import nextIcon from './assets/next.svg';
import { request } from '../../../shared/api/http.ts';
import { queryString, type Page } from '../../../shared/api/page.ts';
import { lookupApi } from '../../../shared/api/lookupApi.ts';
const defaults: TemplateFields = {
  key: '',
  name: '',
  stage: '',
  areaId: '',
  base: 'START',
  offset: 0,
  needsReview: false,
  active: true,
};
const required = { required: true, whitespace: true, message: '값을 입력해 주세요.' };
const offsetRule = {
  type: 'integer' as const,
  min: -3660,
  max: 3660,
  message: '-3660~3660 사이의 정수를 입력해 주세요.',
};

const pageSize = 10;
const headings = [
  '코드/명칭',
  '명칭',
  '단계',
  '영역',
  '태그',
  '마감 기준(기본)',
  '길이별 보정',
  '수행',
  '시스템',
  '연결 문서',
  '리더확인',
  '관리',
];
const action =
  'inline-flex h-[38px] items-center justify-center gap-1 rounded-md border px-3 text-[13px] font-semibold whitespace-nowrap';
const secondaryAction =
  action + ' border-(--ds-border) bg-(--ds-workspaceSurface) text-(--ds-text) enabled:hover:bg-(--ds-subtle)';

export function AdminTemplates({
  businessId,
  businesses,
  onBusinessChange,
}: {
  businessId: string;
  businesses: { value: string; label: string }[];
  onBusinessChange?: (id: string) => void;
}) {
  const [areas, setAreas] = useState<{ value: string; label: string }[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [saving, setSaving] = useState(false);
  const lock = useRef(false);
  const path = '/admin/templates';
  const [rows, setRows] = useState<Template[]>([]);
  const scenario = loadError ? 'error' : loading ? 'loading' : 'ready';
  const retry = () => reload((value) => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setLoadError(false);
    async function load() {
      const filters = { businessId, size: 100 };
      const [first, lookup] = await Promise.all([
        request<Page<Template>>(path + '?' + queryString({ ...filters, page: 1 }), { signal: controller.signal }),
        lookupApi.list('areas', businessId, controller.signal),
      ]);
      const items = [...first.items];
      for (let page = 2; page <= first.totalPages; page += 1) {
        const result = await request<Page<Template>>(path + '?' + queryString({ ...filters, page }), {
          signal: controller.signal,
        });
        items.push(...result.items);
      }
      if (controller.signal.aborted) return;
      setRows(items);
      setAreas(lookup.items.filter((area) => area.active).map((area) => ({ value: area.id, label: area.name })));
      setLoading(false);
    }
    void load().catch(() => {
      if (!controller.signal.aborted) {
        setLoading(false);
        setLoadError(true);
      }
    });
    return () => controller.abort();
  }, [businessId, revision]);

  const [screen, setScreen] = useState<'list' | 'detail' | 'create' | 'edit' | 'history'>(() =>
    new URLSearchParams(location.search).get('mode') === 'template-history' ? 'history' : 'list',
  );
  const [selectedId, setSelectedId] = useState('');
  const [stageFilter, setStageFilter] = useState<string>();
  const [areaFilter, setAreaFilter] = useState<string>();
  const [reviewFilter, setReviewFilter] = useState<boolean>();
  const [query, setQuery] = useState('');
  const [notice, setNotice] = useState('');
  const [saveError, setSaveError] = useState('');
  const [form] = Form.useForm<TemplateFields>();
  const base = Form.useWatch('base', form);
  const offset = Form.useWatch('offset', form);
  const [previewDate, setPreviewDate] =
    useState<Parameters<NonNullable<React.ComponentProps<typeof CalendarDatePicker>['onChange']>>[0]>(null);
  const selected = rows.find((row) => row.id === selectedId);
  const editing = screen === 'edit';
  const [page, setPage] = useState(1);
  useEffect(() => {
    if (screen === 'create' || screen === 'edit') form.resetFields();
  }, [screen, form, selectedId]);
  const visible = rows.filter(
    (row) =>
      (row.name + ' ' + row.key).toLowerCase().includes(query.trim().toLowerCase()) &&
      (!stageFilter || row.stage === stageFilter) &&
      (!areaFilter || row.areaId === areaFilter) &&
      (reviewFilter === undefined || row.needsReview === reviewFilter),
  );
  const currentPage = Math.min(page, Math.max(1, Math.ceil(visible.length / pageSize)));
  const tabs = (
    <div aria-label="사업 선택" className="flex min-h-[49px] flex-wrap gap-6 border-b border-(--ds-border)">
      {businesses.map((business) => (
        <button
          key={business.value}
          type="button"
          aria-pressed={businessId === business.value}
          disabled={businessId !== business.value && !onBusinessChange}
          className={
            'border-0 border-b-4 bg-transparent px-2 text-sm font-semibold text-(--ds-secondary) ' +
            (businessId === business.value ? 'border-(--ds-brand) text-(--ds-text)!' : 'border-transparent')
          }
          onClick={() => {
            if (businessId !== business.value) onBusinessChange?.(business.value);
          }}
        >
          {business.label}
        </button>
      ))}
    </div>
  );

  function showHistory(open: boolean) {
    const url = new URL(location.href);
    url.searchParams.set('view', 'templates');
    if (open) url.searchParams.set('mode', 'template-history');
    else url.searchParams.delete('mode');
    history.replaceState(history.state, '', url);
    setScreen(open ? 'history' : 'list');
  }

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
    if (!editing && rows.some((row) => row.key === key)) {
      form.setFields([{ name: 'key', errors: ['같은 사업에서 이미 사용하는 키입니다.'] }]);
      return;
    }
    lock.current = true;
    setSaving(true);
    try {
      const { key: _key, ...fields } = values;
      const normalized = {
        ...fields,
        name: values.name.trim(),
        stage: values.stage.trim(),
        offset: values.base === 'ALWAYS' ? 0 : values.offset,
        offsetLong: values.base === 'ALWAYS' ? null : (values.offsetLong ?? null),
        offsetShort: values.base === 'ALWAYS' ? null : (values.offsetShort ?? null),
      };
      const updated = await request<Template>(
        editing && selected ? path + '/' + encodeURIComponent(selected.id) : path,
        {
          method: editing && selected ? 'PATCH' : 'POST',
          body: editing && selected ? { ...normalized, version: selected.version } : { ...normalized, key, businessId },
        },
      );
      setRows((current) =>
        editing ? current.map((item) => (item.id === updated.id ? updated : item)) : [...current, updated],
      );
      setSelectedId(updated.id);
      setNotice('템플릿을 저장했습니다.');
      setScreen(editing ? 'detail' : 'list');
    } catch (cause) {
      setSaveError(cause instanceof Error ? cause.message : '템플릿을 저장하지 못했습니다.');
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }

  const templateForm =
    screen === 'create' || editing ? (
      <>
        {editing && (
          <div className="mb-5 grid gap-3">
            <div>
              <Button type="text" onClick={() => setScreen(editing ? 'detail' : 'list')} aria-label="이전 화면">
                ←
              </Button>
            </div>
            <h2 className="m-0 text-xl font-bold">템플릿 수정</h2>
          </div>
        )}
        {saveError && <Alert className="mb-4" type="error" showIcon title={saveError} />}
        <Form
          key={screen}
          form={form}
          layout="vertical"
          initialValues={editing ? selected : defaults}
          disabled={saving}
          onFinish={save}
          className={
            editing
              ? undefined
              : '[&>section+section]:border-t [&>section+section]:border-(--ds-border) [&>section+section]:pt-4'
          }
        >
          <section className="mb-4">
            <h3 className="mb-3 font-bold">1. 기본 식별 정보</h3>
            <div className={`grid gap-x-4 sm:grid-cols-2 ${editing ? 'lg:grid-cols-3' : ''}`}>
              <Form.Item name="key" label="템플릿 코드" rules={[required]}>
                <Input disabled={editing} />
              </Form.Item>
              <Form.Item name="name" label="할 일 명칭" rules={[required]}>
                <Input />
              </Form.Item>
              <Form.Item name="stage" label="진행 단계" rules={[required, { max: 100 }]}>
                <Input maxLength={100} />
              </Form.Item>
              <Form.Item
                name="areaId"
                label="담당 영역"
                rules={[{ required: true, message: '담당 영역을 선택해 주세요.' }]}
              >
                <Select options={areas} />
              </Form.Item>
              <Form.Item name="tags" label="분류 태그" className={editing ? 'lg:col-span-2' : 'sm:col-span-2'}>
                <Select mode="tags" placeholder="태그 입력 후 Enter" />
              </Form.Item>
            </div>
          </section>
          <section className="mb-4">
            <h3 className="mb-3 font-bold">2. 마감일 연산 규칙</h3>
            <div className={`grid gap-x-4 sm:grid-cols-2 ${editing ? 'lg:grid-cols-4' : ''}`}>
              <Form.Item name="base" label="연산 기준일" rules={[{ required: true }]}>
                <Select options={Object.entries(baseLabels).map(([value, label]) => ({ value, label }))} />
              </Form.Item>
              {base !== 'ALWAYS' && (
                <>
                  <Form.Item name="offset" label="기본 오프셋(일)" rules={[{ required: true }, offsetRule]}>
                    <InputNumber className="w-full" />
                  </Form.Item>
                  <Form.Item name="offsetLong" label="장기 과정 예외(일)" rules={[offsetRule]}>
                    <InputNumber className="w-full" />
                  </Form.Item>
                  <Form.Item name="offsetShort" label="단기 과정 예외(일)" rules={[offsetRule]}>
                    <InputNumber className="w-full" />
                  </Form.Item>
                </>
              )}
            </div>
            <details className="mb-5 text-xs text-(--ds-secondary)">
              <summary className="cursor-pointer">마감일 미리보기</summary>
              {base === 'ALWAYS' ? (
                <p>마감일 없음</p>
              ) : (
                <>
                  <CalendarDatePicker
                    aria-label="예시 기준일"
                    className="mt-2"
                    value={previewDate}
                    onChange={setPreviewDate}
                  />
                  {previewDate &&
                    !Array.isArray(previewDate) &&
                    Number.isInteger(offset) &&
                    Math.abs(offset) <= 3660 && (
                      <p className="mt-3">원계산일 {previewDate.add(offset, 'day').format('YYYY-MM-DD')}</p>
                    )}
                </>
              )}
            </details>
          </section>
          <section className="mb-4">
            <h3 className="mb-3 font-bold">3. 수행 및 외부 연동</h3>
            <div className={`grid gap-x-4 sm:grid-cols-2 ${editing ? 'lg:grid-cols-3' : ''}`}>
              <Form.Item name="performer" label="수행 주체" rules={[{ max: 200 }]}>
                <Input maxLength={200} />
              </Form.Item>
              <Form.Item name="system" label="연동 시스템" rules={[{ max: 200 }]}>
                <Input maxLength={200} />
              </Form.Item>
            </div>
          </section>
          <section>
            <h3 className="mb-3 font-bold">4. 결재(확인) 설정</h3>
            <div className="flex flex-wrap gap-6">
              <Form.Item name="needsReview" label="리더 확인 필요" valuePropName="checked">
                <Switch />
              </Form.Item>
              <Form.Item name="active" label="사용 중" valuePropName="checked">
                <Switch />
              </Form.Item>
            </div>
          </section>
          <div className={editing ? undefined : 'flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between'}>
            <p className={`rounded-md bg-(--ds-brandTintOnSurface) px-3 py-2 text-xs ${editing ? '' : 'm-0'}`}>
              저장 내용은 신규 개설 과정부터 적용됩니다.
            </p>
            <div className={`flex justify-end gap-2 ${editing ? 'mt-4' : ''}`}>
              <Button onClick={() => setScreen(editing ? 'detail' : 'list')}>취소</Button>
              <Button type="primary" htmlType="submit" loading={saving}>
                저장
              </Button>
            </div>
          </div>
        </Form>
      </>
    ) : null;

  if (editing) return <Card className={reportCard + ' mx-auto w-full max-w-[1165px]'}>{templateForm}</Card>;

  if (screen === 'detail' && selected)
    return (
      <div className="grid gap-4">
        {notice && <Alert type="success" showIcon title={notice} />}
        <Card
          title={selected.name}
          className="[&_.ant-card-head-wrapper]:flex-wrap [&_.ant-card-head-wrapper]:gap-2 [&_.ant-card-head-title]:whitespace-normal [&_.ant-card-extra]:ml-0!"
          extra={
            <div className="flex flex-wrap gap-2">
              <Button
                onClick={() => {
                  setScreen('list');
                  setNotice('');
                }}
              >
                목록으로
              </Button>
              <Button disabled title="버전 이력 API 미제공">
                버전 비교·일괄 반영
              </Button>
              <Button type="primary" onClick={() => openForm('edit')}>
                수정
              </Button>
            </div>
          }
        >
          <Descriptions
            bordered
            column={{ xs: 1, sm: 2 }}
            items={[
              { key: 'key', label: '템플릿 키', children: selected.key },
              { key: 'version', label: '버전', children: selected.version },
              { key: 'stage', label: '단계', children: selected.stage },
              {
                key: 'area',
                label: '담당 영역',
                children: areas.find((area) => area.value === selected.areaId)?.label,
              },
              { key: 'base', label: '기준일', children: baseLabels[selected.base] },
              { key: 'offset', label: '오프셋(일)', children: selected.offset },
              { key: 'long', label: '장기 과정 오프셋', children: selected.offsetLong ?? '기본값 사용' },
              { key: 'short', label: '단기 과정 오프셋', children: selected.offsetShort ?? '기본값 사용' },
              { key: 'review', label: '리더 확인', children: selected.needsReview ? '필요' : '선택 안 함' },
              { key: 'active', label: '상태', children: selected.active ? '사용 중' : '보관' },
              { key: 'tags', label: '태그', children: selected.tags?.join(', ') || '—' },
              { key: 'performer', label: '수행자', children: selected.performer || '—' },
              { key: 'system', label: '시스템', children: selected.system || '—' },
              { key: 'document', label: '참고 문서', children: selected.documentId || '—' },
            ]}
          />
        </Card>
      </div>
    );

  if (scenario === 'loading' || scenario === 'error')
    return (
      <Card>
        <FeedbackState
          state={scenario}
          title={scenario === 'error' ? '템플릿을 불러오지 못했습니다.' : undefined}
          onRetry={retry}
        />
      </Card>
    );

  if (screen === 'history') return <TemplateHistory rows={rows} tabs={tabs} onBack={() => showHistory(false)} />;

  const pageRows = visible.slice((currentPage - 1) * pageSize, currentPage * pageSize);
  return (
    <>
      {notice && <Alert className="mb-4" type="success" showIcon title={notice} />}
      <header className="mb-[11px] flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="m-0 font-(family-name:--ds-font-heading) text-[28px] leading-[42px] font-extrabold">
            할 일 템플릿 관리
          </h1>
          <p className="m-0 text-[13px] leading-5 text-(--ds-secondary)">
            기준일·오프셋·리더 확인과 월 반복 규칙을 템플릿으로 관리합니다.
          </p>
        </div>
        <button type="button" className={secondaryAction} onClick={() => showHistory(true)}>
          <img className="size-4 dark:invert" src={historyIcon} alt="" />
          버전 이력 관리
        </button>
      </header>
      <section
        className="ds-workspace-surface @container min-w-0 rounded-xl border border-(--ds-border) px-[21px] pt-[19px] pb-3 max-sm:px-3"
        aria-label="템플릿 목록"
      >
        <h2 className="m-0 mb-2! font-(family-name:--ds-font-heading) text-xl leading-[30px] font-extrabold">목록</h2>
        {tabs}
        <div className="my-4 grid min-w-0 gap-3 @min-[950px]:flex @min-[950px]:flex-wrap @min-[950px]:items-center @min-[950px]:justify-between">
          <div className="grid min-w-0 grid-cols-2 gap-2 @min-[365px]:grid-cols-3 @min-[570px]:grid-cols-[minmax(0,1fr)_108px_108px_104px] @min-[950px]:flex @min-[950px]:items-center">
            <Input
              className="col-span-full h-[42px] min-w-0 w-full! rounded-md! @min-[570px]:col-span-1 @min-[950px]:w-[226px]! bg-(--ds-workspaceSurface)! text-sm! [&_input::placeholder]:text-(--ds-secondary)"
              prefix={<img className="dark:invert" src={searchIcon} alt="" />}
              placeholder="할 일 명칭 또는 코드 검색"
              aria-label="할 일 명칭 또는 코드 검색"
              allowClear
              value={query}
              onChange={(event) => {
                setQuery(event.target.value);
                setPage(1);
              }}
            />
            <Select
              aria-label="진행 단계"
              className="h-[42px]! min-w-0 w-full @min-[950px]:w-[108px] rounded-md! bg-(--ds-workspaceSurface)! [&_.ant-select-placeholder]:text-(--ds-text)!"
              placeholder="단계 전체"
              allowClear
              value={stageFilter}
              suffixIcon={<img className="dark:invert" src={downIcon} alt="" />}
              options={[...new Set(rows.map((row) => row.stage))].map((value) => ({ value, label: value }))}
              onChange={(value) => {
                setStageFilter(value);
                setPage(1);
              }}
            />
            <Select
              aria-label="영역"
              className="h-[42px]! min-w-0 w-full @min-[950px]:w-[108px] rounded-md! bg-(--ds-workspaceSurface)! [&_.ant-select-placeholder]:text-(--ds-text)!"
              placeholder="영역 전체"
              allowClear
              value={areaFilter}
              suffixIcon={<img className="dark:invert" src={downIcon} alt="" />}
              options={areas}
              onChange={(value) => {
                setAreaFilter(value);
                setPage(1);
              }}
            />
            <Select
              aria-label="리더 확인"
              className="h-[42px]! min-w-0 w-full @min-[950px]:w-[104px] rounded-md! bg-(--ds-workspaceSurface)! [&_.ant-select-placeholder]:text-(--ds-text)!"
              placeholder="리더확인"
              allowClear
              value={reviewFilter}
              suffixIcon={<img className="dark:invert" src={downIcon} alt="" />}
              options={[
                { value: true, label: '필요' },
                { value: false, label: '불필요' },
              ]}
              onChange={(value) => {
                setReviewFilter(value);
                setPage(1);
              }}
            />
          </div>
          <div className="flex flex-wrap justify-end gap-2">
            <button
              type="button"
              className={secondaryAction}
              disabled
              title="템플릿 CSV 업로드 API가 제공되지 않습니다."
            >
              <img className="size-4 dark:invert" src={uploadIcon} alt="" />
              CSV 일괄 업로드
            </button>
            <button
              type="button"
              className={
                action +
                ' gap-[7px] border-(--ds-primary) bg-(--ds-primary) px-3.5 font-bold text-(--ds-primaryText) hover:bg-(--ds-primaryHover)'
              }
              onClick={() => openForm('create')}
            >
              <img src={addIcon} alt="" />
              템플릿 추가
            </button>
          </div>
        </div>
        <div className="@min-[1230px]:hidden">
          {pageRows.length ? (
            <ul className="m-0 list-none divide-y divide-(--ds-border) rounded-lg border border-(--ds-border) p-0">
              {pageRows.map((row) => (
                <li
                  key={row.id}
                  className="grid min-w-0 gap-3 px-3 py-3 @min-[460px]:px-4 @min-[540px]:grid-cols-[minmax(0,1.15fr)_auto_minmax(0,1.5fr)_auto] @min-[540px]:items-center @min-[540px]:gap-x-4 @min-[540px]:py-2.5"
                >
                  <div className="flex min-w-0 items-center justify-between gap-2 @min-[540px]:contents">
                    <button
                      type="button"
                      className="min-h-11 min-w-0 flex-1 @min-[540px]:col-start-1 @min-[540px]:row-start-1 border-0 bg-transparent p-0 text-left text-(--ds-text) hover:underline"
                      onClick={() => {
                        setSelectedId(row.id);
                        setScreen('detail');
                      }}
                    >
                      <span className="block text-xs font-semibold tabular-nums text-(--ds-secondary)">{row.key}</span>
                      <strong className="block wrap-anywhere text-[15px] leading-5">{row.name}</strong>
                    </button>
                    <span className="shrink-0 @min-[540px]:col-start-2 @min-[540px]:row-start-1">
                      <StatusTag tone={row.stage === '진행' ? 'progress' : 'neutral'}>{row.stage}</StatusTag>
                    </span>
                    <button
                      type="button"
                      className="inline-flex min-h-11 shrink-0 items-center gap-1 rounded-md border @min-[540px]:col-start-4 @min-[540px]:row-start-1 border-(--ds-border) bg-transparent px-2 text-xs font-bold text-(--ds-link)"
                      aria-label={row.name + ' 편집'}
                      onClick={() => {
                        setSelectedId(row.id);
                        openForm('edit');
                      }}
                    >
                      편집
                      <img src={editIcon} alt="" />
                    </button>
                  </div>
                  <dl className="grid min-w-0 grid-cols-2 gap-x-3 gap-y-2 text-xs @min-[460px]:grid-cols-3 @min-[540px]:col-start-3 @min-[540px]:row-start-1 @min-[540px]:grid-cols-[minmax(0,1fr)_minmax(0,1.45fr)_minmax(0,0.8fr)] [&_dd]:text-[13px] [&_dd]:leading-5">
                    <div>
                      <dt className="text-(--ds-secondary)">영역</dt>
                      <dd className="mt-1 wrap-anywhere">
                        {areas.find((area) => area.value === row.areaId)?.label ?? '—'}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-(--ds-secondary)">마감 기준</dt>
                      <dd className="mt-1 break-keep">
                        {baseLabels[row.base]}
                        {row.base !== 'ALWAYS' && (row.offset >= 0 ? ' +' : ' ') + row.offset + '일'}
                      </dd>
                    </div>
                    <div>
                      <dt className="text-(--ds-secondary)">리더 확인</dt>
                      <dd className="mt-1">{row.needsReview ? '필요' : '선택 안 함'}</dd>
                    </div>
                  </dl>
                </li>
              ))}
            </ul>
          ) : (
            <FeedbackState state="empty" title="표시할 템플릿이 없습니다." />
          )}
        </div>
        <div className="hidden overflow-x-auto rounded-lg border border-(--ds-border) @min-[1230px]:block">
          <table className="w-full min-w-[1230px] table-fixed border-collapse text-left text-[13px] wrap-anywhere [&_td]:px-3 [&_th]:px-3">
            <colgroup>
              <col className="w-24 max-xl:w-16" />
              <col className="w-[207px] max-xl:w-32" />
              <col span={10} />
            </colgroup>
            <thead className="h-[42px] bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary)">
              <tr>
                {headings.map((heading) => (
                  <th key={heading} scope="col" className="max-xl:break-keep xl:whitespace-nowrap last:text-center">
                    {heading}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {pageRows.map((row) => (
                <tr key={row.id} className="h-[55px] border-t border-(--ds-border)">
                  <td className="text-center font-bold">{row.key}</td>
                  <td>
                    <button
                      type="button"
                      className="border-0 bg-transparent p-0 text-left text-(--ds-text) hover:underline"
                      onClick={() => {
                        setSelectedId(row.id);
                        setScreen('detail');
                      }}
                    >
                      {row.name}
                    </button>
                  </td>
                  <td>
                    <StatusTag tone={row.stage === '진행' ? 'progress' : 'neutral'}>{row.stage}</StatusTag>
                  </td>
                  <td>{areas.find((area) => area.value === row.areaId)?.label ?? '—'}</td>
                  <td>
                    <div className="flex flex-wrap gap-1">
                      {row.tags?.length
                        ? row.tags.map((tag) => (
                            <span
                              key={tag}
                              className="rounded-sm border border-(--ds-border) bg-(--ds-subtle) px-1 py-0.5 text-xs"
                            >
                              #{tag.replace(/^#/, '')}
                            </span>
                          ))
                        : '—'}
                    </div>
                  </td>
                  <td>
                    {baseLabels[row.base]}
                    {row.base !== 'ALWAYS' && ` ${row.offset >= 0 ? '+' : ''}${row.offset}일`}
                  </td>
                  <td>
                    {[
                      row.offsetLong != null ? `장기 ${row.offsetLong}일` : '',
                      row.offsetShort != null ? `단기 ${row.offsetShort}일` : '',
                    ]
                      .filter(Boolean)
                      .join(' · ') || '—'}
                  </td>
                  <td>{row.performer || '—'}</td>
                  <td>{row.system || '—'}</td>
                  <td className="max-w-36 wrap-anywhere">{row.documentId || '—'}</td>
                  <td className="text-center">{row.needsReview ? 'Y' : 'N'}</td>
                  <td className="text-center">
                    <button
                      type="button"
                      className="inline-flex items-center gap-1 border-0 bg-transparent px-1 font-bold whitespace-nowrap text-(--ds-brand) hover:underline"
                      onClick={() => {
                        setSelectedId(row.id);
                        openForm('edit');
                      }}
                    >
                      편집
                      <img src={editIcon} alt="" />
                    </button>
                  </td>
                </tr>
              ))}
              {!visible.length && (
                <tr>
                  <td colSpan={headings.length}>
                    <FeedbackState state="empty" title="표시할 템플릿이 없습니다." />
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
        {visible.length > 0 && (
          <Pagination
            className="mt-2 flex min-h-12 items-center justify-center [&_.ant-pagination-item]:border-0! [&_.ant-pagination-item]:bg-transparent!"
            current={currentPage}
            total={visible.length}
            pageSize={pageSize}
            showSizeChanger={false}
            onChange={setPage}
            size="small"
            itemRender={(_, type, element) =>
              type === 'prev' || type === 'next' ? (
                <button
                  type="button"
                  aria-label={type === 'prev' ? '이전 페이지' : '다음 페이지'}
                  className="grid size-6 place-items-center border-0 bg-transparent p-0"
                >
                  <img src={type === 'prev' ? previousIcon : nextIcon} alt="" className="dark:invert" />
                </button>
              ) : (
                element
              )
            }
          />
        )}
      </section>
      <Modal
        title="템플릿 추가"
        open={screen === 'create'}
        centered
        width={800}
        footer={null}
        destroyOnHidden
        closable={!saving}
        keyboard={!saving}
        mask={{ closable: !saving }}
        classNames={{
          header: 'px-4 sm:px-8',
          body:
            'max-h-[70dvh] overflow-y-auto scroll-py-4 px-4 py-4 sm:px-10 ' +
            '[&_input:focus-visible]:outline-hidden! ' +
            '[&_:is(.ant-input,.ant-input-number,.ant-select,.ant-picker):focus-within]:shadow-none! ' +
            '[&_:is(.ant-input,.ant-input-number,.ant-select,.ant-picker):focus-within]:[outline:2px_solid_var(--ds-secondary)]! ' +
            '[&_:is(.ant-input,.ant-input-number,.ant-select,.ant-picker):focus-within]:outline-offset-[-2px]!',
        }}
        onCancel={() => {
          if (!saving) setScreen('list');
        }}
      >
        {screen === 'create' && templateForm}
      </Modal>
    </>
  );
}
