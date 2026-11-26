import { useEffect, useMemo, useState } from 'react';
import { Alert, Button, Checkbox, Drawer, Form, Input, Radio, Select, Table } from 'antd';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { allPages, knowledgeApi, knowledgeErrorMessage, resultTypeLabels } from './knowledgeApi.ts';
import type { Intent, QuestionFeedbackKind, QuestionLog, QuestionLogStatus } from './knowledgeApi.ts';
import { framedTable, formatKst, knowledgeControls, knowledgePanel, knowledgeTable } from './knowledgeUi.ts';
import { type Page } from '../../shared/api/page.ts';

const pageSize = 20;
const statusLabels: Record<QuestionLogStatus, string> = { OPEN: '미처리', RESOLVED: '처리 완료' };
const feedbackLabels: Record<QuestionFeedbackKind, string> = {
  NO_SUITABLE_CANDIDATE: '맞는 후보 없음',
  ANSWER_NOT_HELPFUL: '답변으로 해결되지 않음',
  PRIVACY_REDACTED: '개인정보 가림 기록',
};
type Scope = 'no-answer' | 'all';
type StatusFilter = QuestionLogStatus | 'ALL';

export function AdminQuestionLogs({
  businessId,
  onNavigate,
}: {
  businessId: string;
  onNavigate: (menu: string) => void;
}) {
  const [scope, setScope] = useState<Scope>('no-answer');
  const [status, setStatus] = useState<StatusFilter>('OPEN');
  const [page, setPage] = useState(1);
  const [result, setResult] = useState<Page<QuestionLog>>();
  const [intents, setIntents] = useState<Intent[]>([]);
  const [loadError, setLoadError] = useState(false);
  const [revision, reload] = useState(0);
  const [selected, setSelected] = useState<QuestionLog>();
  const [notice, setNotice] = useState('');
  const retry = () => reload((value) => value + 1);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError(false);
    setResult(undefined);
    knowledgeApi
      .questionLogs(
        {
          businessId,
          noAnswer: scope === 'no-answer' ? true : undefined,
          status: status === 'ALL' ? undefined : status,
          page,
          size: pageSize,
        },
        controller.signal,
      )
      .then((data) => {
        if (controller.signal.aborted) return;
        if (page > 1 && !data.items.length && data.totalPages < page) {
          setPage(Math.max(1, data.totalPages));
          return;
        }
        setResult(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true);
      });
    return () => controller.abort();
  }, [businessId, scope, status, page, revision]);

  useEffect(() => {
    const controller = new AbortController();
    allPages((page, size) => knowledgeApi.intents({ businessId, page, size }, controller.signal))
      .then((data) => {
        if (!controller.signal.aborted) setIntents(data.items);
      })
      .catch(() => {});
    return () => controller.abort();
  }, [businessId, revision]);

  const intentNames = useMemo(() => new Map(intents.map((item) => [item.id, item.name])), [intents]);
  const intentName = (value: string | null) => (value ? (intentNames.get(value) ?? '확인할 수 없는 의도') : '—');

  return (
    <section aria-labelledby="question-log-title" className={'grid min-w-0 gap-5 ' + knowledgeControls}>
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 id="question-log-title" className="m-0 text-[28px] leading-10 font-bold">
            답 없음 질문 처리
          </h1>
          <p className="mb-0 mt-1 text-xs text-(--ds-secondary)">
            물어보기에서 답을 찾지 못한 질문을 확인하고, 의도·예시·Q&A로 보완한 뒤 처리 결과를 남깁니다.
          </p>
        </div>
        <Button onClick={() => onNavigate('knowledge')}>지식 관리로 이동</Button>
      </header>
      <div className="flex flex-wrap items-center gap-3 [&_.ant-radio-button-wrapper]:h-10 [&_.ant-radio-button-wrapper]:leading-[38px] [&_.ant-select]:h-10">
        <Radio.Group
          aria-label="질문 범위"
          optionType="button"
          value={scope}
          onChange={(event) => {
            setScope(event.target.value);
            setPage(1);
          }}
          options={[
            { value: 'no-answer', label: '답 없음만' },
            { value: 'all', label: '전체 질문' },
          ]}
        />
        <Select
          aria-label="처리 상태"
          className="min-w-32"
          value={status}
          onChange={(value) => {
            setStatus(value);
            setPage(1);
          }}
          options={[
            { value: 'OPEN', label: '미처리' },
            { value: 'RESOLVED', label: '처리 완료' },
            { value: 'ALL', label: '상태 전체' },
          ]}
        />
        {result && (
          <span className="text-xs text-(--ds-secondary) sm:ml-auto">총 {result.totalElements}건 · 최신순</span>
        )}
      </div>
      <p className="m-0 flex items-start gap-2 rounded-md bg-(--ds-brandTintOnPage) p-3.5 text-xs">
        <span aria-hidden="true" className="text-(--ds-brand)">
          ⓘ
        </span>
        <span>
          개인정보가 감지된 질문은 가린 문장만 저장되며 원문은 표시되지 않습니다. 질문은 자동으로 학습 데이터에 들어가지
          않고, 관리자가 예시로 추가한 경우에만 검색에 반영됩니다.
        </span>
      </p>
      {notice && <Alert type="success" showIcon closable title={notice} onClose={() => setNotice('')} />}
      {loadError ? (
        <FeedbackState state="error" title="질문 기록을 불러오지 못했습니다." onRetry={retry} />
      ) : !result ? (
        <FeedbackState state="loading" />
      ) : !result.items.length ? (
        <FeedbackState
          state="empty"
          title={
            scope === 'no-answer' && status === 'OPEN'
              ? '처리할 답 없음 질문이 없습니다.'
              : '조건에 맞는 질문 기록이 없습니다.'
          }
        />
      ) : (
        <div className={knowledgePanel + ' p-5 sm:p-8'}>
          <Table<QuestionLog>
            className={knowledgeTable + ' ' + framedTable}
            size="middle"
            rowKey="id"
            dataSource={result.items}
            scroll={{ x: 760 }}
            pagination={{
              current: page,
              pageSize,
              total: result.totalElements,
              showSizeChanger: false,
              onChange: setPage,
            }}
            columns={[
              {
                title: '질문 일시',
                width: 168,
                render: (_, row) => <span className="tabular-nums">{formatKst(row.createdAt)}</span>,
              },
              { title: '질문', render: (_, row) => <span className="[overflow-wrap:anywhere]">{row.question}</span> },
              {
                title: '결과',
                width: 150,
                render: (_, row) => (
                  <div className="grid justify-items-start gap-1">
                    <StatusTag tone={row.resultType === 'NO_ANSWER' ? 'warning' : 'neutral'}>
                      {resultTypeLabels[row.resultType]}
                    </StatusTag>
                    {row.feedbackKind && (
                      <span className="text-xs text-(--ds-secondary)">{feedbackLabels[row.feedbackKind]}</span>
                    )}
                  </div>
                ),
              },
              {
                title: '상태',
                width: 96,
                render: (_, row) => (
                  <StatusTag tone={row.status === 'RESOLVED' ? 'success' : 'progress'}>
                    {statusLabels[row.status]}
                  </StatusTag>
                ),
              },
              { title: '연결 의도', width: 150, render: (_, row) => intentName(row.linkedIntentId) },
              {
                title: '처리',
                width: 80,
                render: (_, row) => (
                  <Button size="small" color="primary" variant="outlined" onClick={() => setSelected(row)}>
                    처리
                  </Button>
                ),
              },
            ]}
          />
        </div>
      )}
      <QuestionLogDrawer
        log={selected}
        intents={intents}
        onClose={() => setSelected(undefined)}
        onConflict={retry}
        onSaved={(saved, message) => {
          setSelected(undefined);
          setNotice(message);
          setResult(
            (current) =>
              current && { ...current, items: current.items.map((item) => (item.id === saved.id ? saved : item)) },
          );
          retry();
        }}
      />
    </section>
  );
}

type Fields = { status: QuestionLogStatus; resolution: string; linkedIntentId?: string; addExample: boolean };

function QuestionLogDrawer({
  log,
  intents,
  onClose,
  onSaved,
  onConflict,
}: {
  log?: QuestionLog;
  intents: Intent[];
  onClose: () => void;
  onConflict: () => void;
  onSaved: (log: QuestionLog, message: string) => void;
}) {
  const [form] = Form.useForm<Fields>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const linked = Form.useWatch('linkedIntentId', form);

  useEffect(() => {
    if (!log) return;
    setError('');
    form.setFieldsValue({
      status: log.status === 'OPEN' ? 'RESOLVED' : log.status,
      resolution: log.resolution ?? '',
      linkedIntentId: log.linkedIntentId ?? undefined,
      addExample: false,
    });
  }, [form, log]);

  async function save(values: Fields) {
    if (!log) return;
    setBusy(true);
    setError('');
    let exampleAdded = false;
    try {
      if (values.addExample && values.linkedIntentId) {
        await knowledgeApi.createExample(values.linkedIntentId, log.question);
        exampleAdded = true;
      }
      const saved = await knowledgeApi.updateQuestionLog(log.id, {
        status: values.status,
        resolution: values.resolution.trim() || null,
        linkedIntentId: values.linkedIntentId ?? null,
        version: log.version,
      });
      onSaved(saved, exampleAdded ? '예시 질문을 추가하고 처리 결과를 저장했습니다.' : '처리 결과를 저장했습니다.');
    } catch (err) {
      const message = knowledgeErrorMessage(err);
      setError(exampleAdded ? '예시 질문은 추가했지만 처리 결과를 저장하지 못했습니다. ' + message : message);
      if (exampleAdded) form.setFieldValue('addExample', false);
      if (message.startsWith('다른 사용자가')) onConflict();
    } finally {
      setBusy(false);
    }
  }

  const activeIntents = intents.filter((item) => item.active || item.id === log?.linkedIntentId);
  return (
    <Drawer
      title="질문 처리"
      open={!!log}
      onClose={onClose}
      size={480}
      destroyOnHidden
      footer={
        <div className="flex justify-end gap-2">
          <Button onClick={onClose}>취소</Button>
          <Button type="primary" loading={busy} onClick={() => form.submit()}>
            저장
          </Button>
        </div>
      }
    >
      {log && (
        <div className="grid gap-5">
          <dl className="m-0 grid gap-2 rounded-lg bg-(--ds-brandTintOnSurface) p-4 text-[13px]">
            <dt className="text-xs text-(--ds-secondary)">질문</dt>
            <dd className="m-0 font-semibold [overflow-wrap:anywhere]">{log.question}</dd>
            <dt className="mt-2 text-xs text-(--ds-secondary)">질문 일시 · 결과</dt>
            <dd className="m-0">
              {formatKst(log.createdAt)} · {resultTypeLabels[log.resultType]}
              {log.noAnswer && log.resultType !== 'NO_ANSWER' ? ' (사용자가 답 없음 표시)' : ''}
            </dd>
          </dl>
          {error && <Alert type="error" showIcon title={error} />}
          <Form form={form} layout="vertical" onFinish={save} requiredMark={false}>
            <Form.Item
              label="연결 의도"
              name="linkedIntentId"
              extra="이 질문을 보완한 의도를 연결합니다. 새 의도나 Q&A가 필요하면 지식 관리에서 먼저 등록하세요."
            >
              <Select
                allowClear
                showSearch={{ optionFilterProp: 'label' }}
                placeholder="의도 선택"
                aria-label="연결 의도"
                options={activeIntents.map((item) => ({
                  value: item.id,
                  label: `${item.name} (${item.key})${item.active ? '' : ' · 비활성'}`,
                }))}
              />
            </Form.Item>
            <Form.Item name="addExample" valuePropName="checked">
              <Checkbox disabled={!linked}>이 질문을 연결 의도의 예시 질문으로 추가 (검색에 바로 반영)</Checkbox>
            </Form.Item>
            <Form.Item
              label="처리 내용"
              name="resolution"
              rules={[
                { max: 2000, message: '2000자 이하로 입력해 주세요.' },
                { whitespace: true, message: '공백만 입력할 수 없습니다.' },
              ]}
            >
              <Input.TextArea rows={4} maxLength={2000} showCount placeholder="예: 연차 신청 의도에 예시 질문 추가" />
            </Form.Item>
            <Form.Item label="처리 상태" name="status" rules={[{ required: true }]}>
              <Radio.Group
                options={[
                  { value: 'RESOLVED', label: '처리 완료' },
                  { value: 'OPEN', label: '미처리 유지' },
                ]}
              />
            </Form.Item>
          </Form>
        </div>
      )}
    </Drawer>
  );
}
