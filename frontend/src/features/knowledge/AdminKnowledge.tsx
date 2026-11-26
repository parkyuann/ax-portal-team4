import { useEffect, useMemo, useState } from 'react';
import {
  Alert,
  AutoComplete,
  Button,
  Checkbox,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Radio,
  Select,
  Table,
  Tabs,
} from 'antd';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import type { LeaderDocument } from '../documents/documentApi.ts';
import {
  allPages,
  knowledgeApi,
  knowledgeErrorMessage,
  screenPathSuggestions,
  targetTypeLabels,
} from './knowledgeApi.ts';
import type { Intent, IntentExample, IntentTargetType, QaItem } from './knowledgeApi.ts';
import { framedTable, knowledgeControls, knowledgePanel, knowledgeTable } from './knowledgeUi.ts';
import { QuestionEvaluation } from './QuestionEvaluation.tsx';
import { type Page } from '../../shared/api/page.ts';

const pageSize = 20;
type Tab = 'intents' | 'qa' | 'evaluation';

function ActiveTag({ active }: { active: boolean }) {
  return <StatusTag tone={active ? 'success' : 'neutral'}>{active ? '사용' : '사용 안 함'}</StatusTag>;
}

/** 목록 조회 공통 상태. 검색어·페이지·재조회와 빈 페이지 보정을 한 곳에서 처리한다. */
function usePagedList<T>(
  load: (query: { q: string; page: number }, signal: AbortSignal) => Promise<Page<T>>,
  deps: unknown[],
) {
  const [q, setQ] = useState('');
  const [page, setPage] = useState(1);
  const [result, setResult] = useState<Page<T>>();
  const [error, setError] = useState(false);
  const [revision, reload] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setError(false);
    setResult(undefined);
    load({ q, page }, controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        if (page > 1 && !data.items.length && data.totalPages < page) {
          setPage(Math.max(1, data.totalPages));
          return;
        }
        setResult(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setError(true);
      });
    return () => controller.abort();
  }, [q, page, revision, ...deps]);
  return {
    q,
    search: (value: string) => {
      setQ(value.trim());
      setPage(1);
    },
    page,
    setPage,
    result,
    setResult,
    error,
    retry: () => reload((value) => value + 1),
  };
}

export function AdminKnowledge({ businessId, onNavigate }: { businessId: string; onNavigate: (menu: string) => void }) {
  const [tab, setTab] = useState<Tab>('intents');
  const [notice, setNotice] = useState('');
  return (
    <section aria-labelledby="knowledge-title" className={'grid min-w-0 gap-5 ' + knowledgeControls}>
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 id="knowledge-title" className="m-0 text-[28px] leading-10 font-bold">
            지식 관리
          </h1>
          <p className="mb-0 mt-1 text-xs text-(--ds-secondary)">
            물어보기가 답을 찾는 의도·예시 질문과 등록 Q&A를 관리합니다. 저장하면 다음 질문부터 바로 반영됩니다.
          </p>
        </div>
        <Button onClick={() => onNavigate('question-logs')}>답 없음 질문 처리로 이동</Button>
      </header>
      {notice && <Alert type="success" showIcon closable title={notice} onClose={() => setNotice('')} />}
      <Tabs
        className="min-w-0 [&_.ant-tabs-nav]:mb-5! [&_.ant-tabs-tab]:text-[15px] [&_.ant-tabs-body-holder]:min-w-0 [&_.ant-tabs-content]:min-w-0 [&_.ant-tabs-tabpane]:min-w-0"
        activeKey={tab}
        onChange={(key) => setTab(key as Tab)}
        destroyOnHidden
        items={[
          {
            key: 'intents',
            label: '의도 · 예시 질문',
            children: <IntentPanel businessId={businessId} onNotice={setNotice} />,
          },
          { key: 'qa', label: '등록 Q&A', children: <QaPanel businessId={businessId} onNotice={setNotice} /> },
          { key: 'evaluation', label: '평가', children: <QuestionEvaluation businessId={businessId} /> },
        ]}
      />
    </section>
  );
}

function SearchBar({
  placeholder,
  label,
  onSearch,
  action,
}: {
  placeholder: string;
  label: string;
  onSearch: (value: string) => void;
  action: React.ReactNode;
}) {
  return (
    <div className="mb-4 flex flex-wrap items-center justify-between gap-3 [&_.ant-btn]:min-h-10 [&_.ant-input-affix-wrapper]:min-h-10">
      <Input.Search
        aria-label={label}
        className="max-w-90"
        allowClear
        maxLength={200}
        placeholder={placeholder}
        onSearch={onSearch}
      />
      {action}
    </div>
  );
}

/* ---------- 의도 ---------- */

function IntentPanel({ businessId, onNotice }: { businessId: string; onNotice: (message: string) => void }) {
  const list = usePagedList<Intent>(
    ({ q, page }, signal) => knowledgeApi.intents({ businessId, q, page, size: pageSize }, signal),
    [businessId],
  );
  const [editing, setEditing] = useState<Intent | 'new'>();
  const [examplesOf, setExamplesOf] = useState<Intent>();
  const [error, setError] = useState('');
  const [toggling, setToggling] = useState<string>();

  async function toggle(intent: Intent) {
    setToggling(intent.id);
    setError('');
    try {
      const saved = await knowledgeApi.updateIntent(intent.id, { active: !intent.active, version: intent.version });
      list.setResult(
        (current) =>
          current && { ...current, items: current.items.map((item) => (item.id === saved.id ? saved : item)) },
      );
      onNotice(`'${saved.name}' 의도를 ${saved.active ? '사용' : '사용 안 함'}으로 바꿨습니다.`);
    } catch (err) {
      setError(knowledgeErrorMessage(err));
      list.retry();
    } finally {
      setToggling(undefined);
    }
  }

  return (
    <>
      <SearchBar
        label="의도 검색"
        placeholder="의도 키·이름 검색"
        onSearch={list.search}
        action={
          <Button type="primary" onClick={() => setEditing('new')}>
            + 의도 등록
          </Button>
        }
      />
      {error && <Alert className="mb-4" type="error" showIcon title={error} />}
      {list.error ? (
        <FeedbackState state="error" title="의도 목록을 불러오지 못했습니다." onRetry={list.retry} />
      ) : !list.result ? (
        <FeedbackState state="loading" />
      ) : !list.result.items.length ? (
        <FeedbackState state="empty" title={list.q ? '검색 결과가 없습니다.' : '등록된 의도가 없습니다.'} />
      ) : (
        <div className={knowledgePanel + ' p-5 sm:p-8'}>
          <Table<Intent>
            className={knowledgeTable + ' ' + framedTable}
            size="middle"
            rowKey="id"
            dataSource={list.result.items}
            scroll={{ x: 820 }}
            pagination={{
              current: list.page,
              pageSize,
              total: list.result.totalElements,
              showSizeChanger: false,
              onChange: list.setPage,
            }}
            columns={[
              {
                title: '의도 키',
                dataIndex: 'key',
                width: 150,
                render: (value) => <code className="text-xs [overflow-wrap:anywhere]">{value}</code>,
              },
              { title: '이름', dataIndex: 'name' },
              {
                title: '연결 대상',
                width: 220,
                render: (_, row) => (
                  <span className="[overflow-wrap:anywhere]">
                    {targetTypeLabels[row.targetType]} · {row.targetKey}
                  </span>
                ),
              },
              { title: '상태', width: 96, render: (_, row) => <ActiveTag active={row.active} /> },
              {
                title: '관리',
                width: 230,
                render: (_, row) => (
                  <div className="flex flex-wrap gap-1.5">
                    <Button size="small" onClick={() => setExamplesOf(row)}>
                      예시 질문
                    </Button>
                    <Button size="small" onClick={() => setEditing(row)}>
                      수정
                    </Button>
                    <Button size="small" loading={toggling === row.id} onClick={() => void toggle(row)}>
                      {row.active ? '사용 중지' : '다시 사용'}
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        </div>
      )}
      <IntentFormModal
        businessId={businessId}
        intent={editing}
        onClose={() => setEditing(undefined)}
        onSaved={(saved, created) => {
          setEditing(undefined);
          onNotice(`'${saved.name}' 의도를 ${created ? '등록' : '수정'}했습니다.`);
          list.retry();
        }}
      />
      <ExampleDrawer intent={examplesOf} onClose={() => setExamplesOf(undefined)} onNotice={onNotice} />
    </>
  );
}

type IntentFields = { key: string; name: string; targetType: IntentTargetType; targetKey: string; active: boolean };

function useTargetOptions(businessId: string, open: boolean) {
  const [qa, setQa] = useState<QaItem[]>([]);
  const [documents, setDocuments] = useState<LeaderDocument[]>([]);
  useEffect(() => {
    if (!open) return;
    const controller = new AbortController();
    allPages((page, size) => knowledgeApi.qa({ businessId, page, size }, controller.signal))
      .then((data) => {
        if (!controller.signal.aborted) setQa(data.items);
      })
      .catch(() => {});
    allPages((page, size) => knowledgeApi.documents({ businessId, page, size }, controller.signal))
      .then((data) => {
        if (!controller.signal.aborted) setDocuments(data.items);
      })
      .catch(() => {});
    return () => controller.abort();
  }, [businessId, open]);
  return { qa, documents };
}

function IntentFormModal({
  businessId,
  intent,
  onClose,
  onSaved,
}: {
  businessId: string;
  intent?: Intent | 'new';
  onClose: () => void;
  onSaved: (intent: Intent, created: boolean) => void;
}) {
  const [form] = Form.useForm<IntentFields>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const created = intent === 'new';
  const targetType = Form.useWatch('targetType', form);
  const { qa, documents } = useTargetOptions(businessId, !!intent);

  useEffect(() => {
    if (!intent) return;
    setError('');
    form.resetFields();
    if (intent !== 'new')
      form.setFieldsValue({
        key: intent.key,
        name: intent.name,
        targetType: intent.targetType,
        targetKey: intent.targetKey,
        active: intent.active,
      });
    else form.setFieldsValue({ targetType: 'QA', active: true });
  }, [form, intent]);

  async function save(values: IntentFields) {
    if (!intent) return;
    setBusy(true);
    setError('');
    try {
      const targetKey = values.targetKey.trim();
      const saved =
        intent === 'new'
          ? await knowledgeApi.createIntent({
              businessId,
              key: values.key.trim(),
              name: values.name.trim(),
              targetType: values.targetType,
              targetKey,
              active: values.active,
            })
          : await knowledgeApi.updateIntent(intent.id, {
              name: values.name.trim(),
              active: values.active,
              version: intent.version,
              ...(values.targetType !== intent.targetType || targetKey !== intent.targetKey
                ? { targetType: values.targetType, targetKey }
                : {}),
            });
      onSaved(saved, intent === 'new');
    } catch (err) {
      setError(knowledgeErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  const required = (label: string, max: number) => [
    { required: true, whitespace: true, message: label + '을(를) 입력해 주세요.' },
    { max, message: `${max}자 이하로 입력해 주세요.` },
  ];
  return (
    <Modal
      title={created ? '의도 등록' : '의도 수정'}
      open={!!intent}
      onCancel={onClose}
      confirmLoading={busy}
      okText="저장"
      cancelText="취소"
      onOk={() => form.submit()}
      destroyOnHidden
    >
      {error && <Alert className="mb-4" type="error" showIcon title={error} />}
      <Form form={form} layout="vertical" onFinish={save} requiredMark={false}>
        <Form.Item
          label="의도 키"
          name="key"
          rules={required('의도 키', 100)}
          extra={
            created ? '사업 안에서 겹치지 않는 영문 키. 등록 후에는 바꿀 수 없습니다.' : '의도 키는 바꿀 수 없습니다.'
          }
        >
          <Input disabled={!created} placeholder="예: leave-request" />
        </Form.Item>
        <Form.Item label="이름" name="name" rules={required('이름', 200)}>
          <Input placeholder="예: 연차 신청 방법" />
        </Form.Item>
        <Form.Item label="연결 대상 종류" name="targetType" rules={[{ required: true }]}>
          <Radio.Group
            optionType="button"
            onChange={() => form.setFieldValue('targetKey', undefined)}
            options={(['QA', 'DOC', 'SCREEN'] as const).map((value) => ({ value, label: targetTypeLabels[value] }))}
          />
        </Form.Item>
        <Form.Item
          label="연결 대상"
          name="targetKey"
          rules={required('연결 대상', 500)}
          extra={
            targetType === 'QA'
              ? '같은 사업의 사용 중인 Q&A를 고릅니다.'
              : targetType === 'DOC'
                ? '같은 사업의 사용 중인 문서를 고릅니다.'
                : '슬래시(/)로 시작하는 내부 화면 경로입니다.'
          }
        >
          {targetType === 'QA' ? (
            <Select
              showSearch={{ optionFilterProp: 'label' }}
              placeholder="Q&A 선택"
              aria-label="연결 Q&A"
              options={qa
                .filter((item) => item.active)
                .map((item) => ({ value: item.key, label: `${item.key} · ${item.question}` }))}
            />
          ) : targetType === 'DOC' ? (
            <Select
              showSearch={{ optionFilterProp: 'label' }}
              placeholder="문서 선택"
              aria-label="연결 문서"
              options={documents.filter((item) => item.active).map((item) => ({ value: item.id, label: item.title }))}
            />
          ) : (
            <AutoComplete
              aria-label="연결 화면 경로"
              placeholder="/my-tasks"
              options={screenPathSuggestions.map((value) => ({ value }))}
            />
          )}
        </Form.Item>
        <Form.Item name="active" valuePropName="checked">
          <Checkbox>물어보기에서 사용</Checkbox>
        </Form.Item>
      </Form>
    </Modal>
  );
}

/* ---------- 예시 질문 ---------- */

function ExampleDrawer({
  intent,
  onClose,
  onNotice,
}: {
  intent?: Intent;
  onClose: () => void;
  onNotice: (message: string) => void;
}) {
  const [rows, setRows] = useState<IntentExample[]>();
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [draft, setDraft] = useState('');
  const [editing, setEditing] = useState<{ id: string; question: string }>();
  const [busy, setBusy] = useState<string>();
  const [error, setError] = useState('');

  useEffect(() => {
    if (!intent) return;
    const controller = new AbortController();
    setRows(undefined);
    setLoadError(false);
    allPages((page, size) => knowledgeApi.examples(intent.id, { page, size }, controller.signal))
      .then((data) => {
        if (!controller.signal.aborted) setRows(data.items);
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true);
      });
    return () => controller.abort();
  }, [intent, revision]);

  useEffect(() => {
    setDraft('');
    setEditing(undefined);
    setError('');
  }, [intent]);

  async function run(key: string, action: () => Promise<IntentExample>, message: string) {
    setBusy(key);
    setError('');
    try {
      const saved = await action();
      setRows(
        (current) =>
          current &&
          (current.some((item) => item.id === saved.id)
            ? current.map((item) => (item.id === saved.id ? saved : item))
            : [saved, ...current]),
      );
      onNotice(message);
      return true;
    } catch (err) {
      setError(knowledgeErrorMessage(err));
      reload((value) => value + 1);
      return false;
    } finally {
      setBusy(undefined);
    }
  }

  const question = draft.trim();
  return (
    <Drawer
      title={intent ? `예시 질문 · ${intent.name}` : '예시 질문'}
      open={!!intent}
      onClose={onClose}
      size={560}
      destroyOnHidden
    >
      {intent && (
        <div className="grid gap-4">
          <p className="m-0 text-xs text-(--ds-secondary)">
            사용자가 실제로 물어볼 문장을 등록합니다. 저장하면 검색에 바로 반영됩니다.
          </p>
          <div className="flex gap-2">
            <Input
              aria-label="새 예시 질문"
              maxLength={1000}
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              placeholder="예: 연차는 어디서 신청하나요?"
              onPressEnter={() => {
                if (question && !busy)
                  void run(
                    'new',
                    () => knowledgeApi.createExample(intent.id, question),
                    '예시 질문을 추가했습니다.',
                  ).then((ok) => {
                    if (ok) setDraft('');
                  });
              }}
            />
            <Button
              type="primary"
              disabled={!question}
              loading={busy === 'new'}
              onClick={() =>
                void run(
                  'new',
                  () => knowledgeApi.createExample(intent.id, question),
                  '예시 질문을 추가했습니다.',
                ).then((ok) => {
                  if (ok) setDraft('');
                })
              }
            >
              추가
            </Button>
          </div>
          {error && <Alert type="error" showIcon title={error} />}
          {loadError ? (
            <FeedbackState
              state="error"
              title="예시 질문을 불러오지 못했습니다."
              onRetry={() => reload((value) => value + 1)}
            />
          ) : !rows ? (
            <FeedbackState state="loading" />
          ) : !rows.length ? (
            <FeedbackState state="empty" title="등록된 예시 질문이 없습니다." />
          ) : (
            <ul className="m-0 grid list-none gap-2 p-0">
              {rows.map((row) => (
                <li key={row.id} className="grid gap-2 rounded-lg border border-solid border-(--ds-border) p-3">
                  {editing?.id === row.id ? (
                    <Input.TextArea
                      aria-label="예시 질문 수정"
                      autoSize
                      maxLength={1000}
                      value={editing.question}
                      onChange={(event) => setEditing({ id: row.id, question: event.target.value })}
                    />
                  ) : (
                    <span
                      className={
                        'text-[13px] [overflow-wrap:anywhere] ' +
                        (row.active ? '' : 'text-(--ds-secondary) line-through')
                      }
                    >
                      {row.question}
                    </span>
                  )}
                  <div className="flex flex-wrap items-center gap-1.5">
                    <ActiveTag active={row.active} />
                    <span className="flex-1" />
                    {editing?.id === row.id ? (
                      <>
                        <Button size="small" onClick={() => setEditing(undefined)}>
                          취소
                        </Button>
                        <Button
                          size="small"
                          type="primary"
                          loading={busy === row.id}
                          disabled={!editing.question.trim() || editing.question.trim() === row.question}
                          onClick={() =>
                            void run(
                              row.id,
                              () =>
                                knowledgeApi.updateExample(row.id, {
                                  question: editing.question.trim(),
                                  version: row.version,
                                }),
                              '예시 질문을 수정했습니다.',
                            ).then((ok) => {
                              if (ok) setEditing(undefined);
                            })
                          }
                        >
                          저장
                        </Button>
                      </>
                    ) : (
                      <>
                        <Button size="small" onClick={() => setEditing({ id: row.id, question: row.question })}>
                          수정
                        </Button>
                        <Button
                          size="small"
                          loading={busy === row.id}
                          onClick={() =>
                            void run(
                              row.id,
                              () => knowledgeApi.updateExample(row.id, { active: !row.active, version: row.version }),
                              row.active ? '예시 질문 사용을 중지했습니다.' : '예시 질문을 다시 사용합니다.',
                            )
                          }
                        >
                          {row.active ? '사용 중지' : '다시 사용'}
                        </Button>
                      </>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </Drawer>
  );
}

/* ---------- Q&A ---------- */

function QaPanel({ businessId, onNotice }: { businessId: string; onNotice: (message: string) => void }) {
  const list = usePagedList<QaItem>(
    ({ q, page }, signal) => knowledgeApi.qa({ businessId, q, page, size: pageSize }, signal),
    [businessId],
  );
  const [editing, setEditing] = useState<QaItem | 'new'>();
  const [error, setError] = useState('');
  const [toggling, setToggling] = useState<string>();
  const { documents } = useTargetOptions(businessId, true);
  const titles = useMemo(() => new Map(documents.map((item) => [item.id, item.title])), [documents]);

  async function toggle(row: QaItem) {
    setToggling(row.id);
    setError('');
    try {
      const saved = await knowledgeApi.updateQa(row.id, { active: !row.active, version: row.version });
      list.setResult(
        (current) =>
          current && { ...current, items: current.items.map((item) => (item.id === saved.id ? saved : item)) },
      );
      onNotice(`'${saved.key}' Q&A를 ${saved.active ? '사용' : '사용 안 함'}으로 바꿨습니다.`);
    } catch (err) {
      setError(knowledgeErrorMessage(err));
      list.retry();
    } finally {
      setToggling(undefined);
    }
  }

  return (
    <>
      <SearchBar
        label="Q&A 검색"
        placeholder="Q&A 키·질문 검색"
        onSearch={list.search}
        action={
          <Button type="primary" onClick={() => setEditing('new')}>
            + Q&A 등록
          </Button>
        }
      />
      {error && <Alert className="mb-4" type="error" showIcon title={error} />}
      {list.error ? (
        <FeedbackState state="error" title="Q&A 목록을 불러오지 못했습니다." onRetry={list.retry} />
      ) : !list.result ? (
        <FeedbackState state="loading" />
      ) : !list.result.items.length ? (
        <FeedbackState state="empty" title={list.q ? '검색 결과가 없습니다.' : '등록된 Q&A가 없습니다.'} />
      ) : (
        <div className={knowledgePanel + ' p-5 sm:p-8'}>
          <Table<QaItem>
            className={knowledgeTable + ' ' + framedTable}
            size="middle"
            rowKey="id"
            dataSource={list.result.items}
            scroll={{ x: 900 }}
            pagination={{
              current: list.page,
              pageSize,
              total: list.result.totalElements,
              showSizeChanger: false,
              onChange: list.setPage,
            }}
            columns={[
              {
                title: 'Q&A 키',
                dataIndex: 'key',
                width: 140,
                render: (value) => <code className="text-xs [overflow-wrap:anywhere]">{value}</code>,
              },
              {
                title: '질문',
                dataIndex: 'question',
                width: 220,
                render: (value) => <span className="[overflow-wrap:anywhere]">{value}</span>,
              },
              {
                title: '답변',
                dataIndex: 'answer',
                render: (value) => (
                  <span className="line-clamp-2 [overflow-wrap:anywhere]" title={value}>
                    {value}
                  </span>
                ),
              },
              {
                title: '출처',
                width: 160,
                render: (_, row) =>
                  row.documentId
                    ? `${titles.get(row.documentId) ?? '문서 ' + row.documentId}${row.page ? ` · ${row.page}쪽` : ''}`
                    : '—',
              },
              { title: '상태', width: 96, render: (_, row) => <ActiveTag active={row.active} /> },
              {
                title: '관리',
                width: 160,
                render: (_, row) => (
                  <div className="flex flex-wrap gap-1.5">
                    <Button size="small" onClick={() => setEditing(row)}>
                      수정
                    </Button>
                    <Button size="small" loading={toggling === row.id} onClick={() => void toggle(row)}>
                      {row.active ? '사용 중지' : '다시 사용'}
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        </div>
      )}
      <QaFormModal
        businessId={businessId}
        item={editing}
        documents={documents}
        onClose={() => setEditing(undefined)}
        onSaved={(saved, created) => {
          setEditing(undefined);
          onNotice(`'${saved.key}' Q&A를 ${created ? '등록' : '수정'}했습니다.`);
          list.retry();
        }}
      />
    </>
  );
}

type QaFields = {
  key: string;
  question: string;
  answer: string;
  documentId?: string;
  page?: number | null;
  active: boolean;
};

function QaFormModal({
  businessId,
  item,
  documents,
  onClose,
  onSaved,
}: {
  businessId: string;
  item?: QaItem | 'new';
  documents: LeaderDocument[];
  onClose: () => void;
  onSaved: (item: QaItem, created: boolean) => void;
}) {
  const [form] = Form.useForm<QaFields>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const created = item === 'new';
  const documentId = Form.useWatch('documentId', form);

  useEffect(() => {
    if (!item) return;
    setError('');
    form.resetFields();
    if (item !== 'new')
      form.setFieldsValue({
        key: item.key,
        question: item.question,
        answer: item.answer,
        documentId: item.documentId ?? undefined,
        page: item.page,
        active: item.active,
      });
    else form.setFieldsValue({ active: true });
  }, [form, item]);

  async function save(values: QaFields) {
    if (!item) return;
    setBusy(true);
    setError('');
    const source = { documentId: values.documentId ?? null, page: values.documentId ? (values.page ?? null) : null };
    try {
      const saved =
        item === 'new'
          ? await knowledgeApi.createQa({
              businessId,
              key: values.key.trim(),
              question: values.question.trim(),
              answer: values.answer.trim(),
              ...source,
              active: values.active,
            })
          : await knowledgeApi.updateQa(item.id, {
              question: values.question.trim(),
              answer: values.answer.trim(),
              active: values.active,
              version: item.version,
              ...(source.documentId !== item.documentId || source.page !== item.page ? source : {}),
            });
      onSaved(saved, item === 'new');
    } catch (err) {
      setError(knowledgeErrorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  const document = documents.find((entry) => entry.id === documentId);
  return (
    <Modal
      title={created ? 'Q&A 등록' : 'Q&A 수정'}
      open={!!item}
      onCancel={onClose}
      confirmLoading={busy}
      okText="저장"
      cancelText="취소"
      onOk={() => form.submit()}
      destroyOnHidden
      width={640}
    >
      {error && <Alert className="mb-4" type="error" showIcon title={error} />}
      <Form form={form} layout="vertical" onFinish={save} requiredMark={false}>
        <Form.Item
          label="Q&A 키"
          name="key"
          rules={[
            { required: true, whitespace: true, message: 'Q&A 키를 입력해 주세요.' },
            { max: 100, message: '100자 이하로 입력해 주세요.' },
          ]}
          extra={
            created ? '의도가 이 키로 Q&A를 가리킵니다. 등록 후에는 바꿀 수 없습니다.' : 'Q&A 키는 바꿀 수 없습니다.'
          }
        >
          <Input disabled={!created} placeholder="예: leave-request-howto" />
        </Form.Item>
        <Form.Item
          label="대표 질문"
          name="question"
          rules={[
            { required: true, whitespace: true, message: '질문을 입력해 주세요.' },
            { max: 1000, message: '1000자 이하로 입력해 주세요.' },
          ]}
        >
          <Input maxLength={1000} placeholder="예: 연차는 어떻게 신청하나요?" />
        </Form.Item>
        <Form.Item
          label="답변"
          name="answer"
          rules={[{ required: true, whitespace: true, message: '답변을 입력해 주세요.' }]}
        >
          <Input.TextArea rows={5} placeholder="물어보기에서 그대로 보여 줄 답변" />
        </Form.Item>
        <div className="grid grid-cols-[minmax(0,1fr)_120px] gap-3">
          <Form.Item label="출처 문서 (선택)" name="documentId">
            <Select
              allowClear
              showSearch={{ optionFilterProp: 'label' }}
              placeholder="문서 선택"
              aria-label="출처 문서"
              onChange={() => form.setFieldValue('page', null)}
              options={documents
                .filter((entry) => entry.active || entry.id === documentId)
                .map((entry) => ({ value: entry.id, label: entry.title }))}
            />
          </Form.Item>
          <Form.Item
            label="쪽"
            name="page"
            rules={[
              {
                type: 'number',
                min: 1,
                max: document?.pageCount ?? undefined,
                message: document?.pageCount ? `1~${document.pageCount}쪽` : '1 이상',
              },
            ]}
          >
            <InputNumber
              className="w-full!"
              min={1}
              max={document?.pageCount ?? undefined}
              disabled={!documentId}
              aria-label="출처 쪽"
            />
          </Form.Item>
        </div>
        <Form.Item name="active" valuePropName="checked">
          <Checkbox>물어보기에서 사용</Checkbox>
        </Form.Item>
      </Form>
    </Modal>
  );
}
