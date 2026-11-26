import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, InputNumber, Space, Statistic, Switch, Table, Upload } from 'antd';
import {
  getAnswerThreshold,
  readEvaluationCases,
  requestEvaluation,
  saveAnswerThreshold,
  simulate,
  summarizeEvaluation,
} from './questionEvaluation.ts';
import type { EvaluationRow, SavedAnswerThreshold, Thresholds } from './questionEvaluation.ts';
import { framedTable, knowledgePanel, knowledgeTable } from './knowledgeUi.ts';

const metricCard = 'rounded-xl! bg-(--ds-workspaceSurface)! shadow-none! [&_.ant-statistic-title]:text-xs!';

const labels: Record<string, string> = {
  ANSWER: '등록 Q&A',
  CANDIDATES: '후보',
  DOCUMENTS: '문서',
  SCREEN: '업무 화면',
  NO_ANSWER: '답 없음',
  PRIVACY_WARNING: '개인정보 경고',
  ERROR: '오류',
};

export function QuestionEvaluation({ businessId }: { businessId: string }) {
  const run = useRef<AbortController | null>(null);
  const [rows, setRows] = useState<EvaluationRow[]>([]);
  const [total, setTotal] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [thresholds, setThresholds] = useState<Thresholds>();
  const [directEnabled, setDirectEnabled] = useState(false);
  const [answerThreshold, setAnswerThreshold] = useState(0.8);

  const [savedThreshold, setSavedThreshold] = useState<SavedAnswerThreshold>();
  const [saving, setSaving] = useState(false);
  const [settingError, setSettingError] = useState('');
  const [settingNotice, setSettingNotice] = useState('');
  const [reload, setReload] = useState(0);

  useEffect(() => () => run.current?.abort(), []);
  useEffect(() => {
    const controller = new AbortController();
    getAnswerThreshold(controller.signal)
      .then((setting) => {
        if (controller.signal.aborted) return;
        setSavedThreshold(setting);
        setAnswerThreshold(setting.answerThreshold);
        setSettingError('');
      })
      .catch((cause) => {
        if (controller.signal.aborted) return;
        setSettingError(cause instanceof Error ? cause.message : '저장된 기준값을 불러오지 못했습니다.');
      });
    return () => controller.abort();
  }, [reload]);

  async function persistThreshold() {
    if (!savedThreshold || saving) return;
    setSaving(true);
    setSettingError('');
    setSettingNotice('');
    try {
      const saved = await saveAnswerThreshold(answerThreshold, savedThreshold.version);
      setSavedThreshold(saved);
      setAnswerThreshold(saved.answerThreshold);
      setSettingNotice('바로 답 기준값을 저장했습니다.');
    } catch (cause) {
      setSettingError(cause instanceof Error ? cause.message : '기준값을 저장하지 못했습니다.');
    } finally {
      setSaving(false);
    }
  }

  async function evaluate(file: File) {
    if (run.current) return;
    const controller = new AbortController();
    run.current = controller;
    setBusy(true);
    setError('');
    setRows([]);
    setTotal(0);
    setThresholds(undefined);
    try {
      if (file.size > 2_000_000) throw new Error('2MB 이하의 평가 CSV를 선택해 주세요.');
      const cases = readEvaluationCases(await file.text());
      if (controller.signal.aborted) return;
      setTotal(cases.length);
      let defaults: Thresholds | undefined;
      for (const item of cases) {
        let row: EvaluationRow;
        try {
          const prediction = await requestEvaluation(businessId, item.question, controller.signal);
          if (!defaults) {
            defaults = prediction.thresholds;
            setThresholds(defaults);
            setDirectEnabled(defaults.directAnswersEnabled);
            if (!savedThreshold) setAnswerThreshold(defaults.answerThreshold);
          }
          row = { row: item.row, expected: item.expected, prediction };
        } catch (cause) {
          if (controller.signal.aborted) break;
          row = {
            row: item.row,
            expected: item.expected,
            error: cause instanceof Error ? cause.message : '평가 응답을 받지 못했습니다.',
          };
        }
        if (controller.signal.aborted) break;
        setRows((previous) => [...previous, row]);
      }
    } catch (cause) {
      if (!controller.signal.aborted) {
        setError(cause instanceof Error ? cause.message : '평가를 시작하지 못했습니다.');
      }
    } finally {
      run.current = null;
      setBusy(false);
    }
  }

  const summary = summarizeEvaluation(rows, directEnabled, answerThreshold);
  return (
    <section aria-label="물어보기 평가" className="grid gap-5">
      <div className={knowledgePanel + ' grid gap-4 p-5 text-[13px] sm:p-8'}>
        <p className="m-0">
          합성 질문과 기대 의도를 담은 CSV를 선택해 검색 결과를 비교하세요. 열 이름은 <code>question</code>과{' '}
          <code>expected_intent</code>입니다.
        </p>
        <Space wrap>
          <Upload
            accept=".csv,text/csv"
            showUploadList={false}
            disabled={busy || saving}
            beforeUpload={(file) => {
              void evaluate(file);
              return false;
            }}
          >
            <Button type="primary" disabled={busy || saving}>
              평가 CSV 선택
            </Button>
          </Upload>
          {busy && <Button onClick={() => run.current?.abort()}>평가 중지</Button>}
          {total > 0 && (
            <span role="status">
              {rows.length} / {total}개 평가{!busy && rows.length < total ? ' · 중지' : ''}
            </span>
          )}
        </Space>
        {error && <Alert type="error" showIcon title={error} />}
        {settingError && (
          <Alert
            type="error"
            showIcon
            title={settingError}
            action={
              <Button
                size="small"
                onClick={() => {
                  setSavedThreshold(undefined);
                  setReload((value) => value + 1);
                }}
              >
                저장값 다시 불러오기
              </Button>
            }
          />
        )}
        {settingNotice && <span role="status">{settingNotice}</span>}
        {(thresholds || savedThreshold) && (
          <div className="flex flex-wrap items-center gap-3">
            <label className="flex items-center gap-2">
              <Switch checked={directEnabled} onChange={setDirectEnabled} disabled={busy} />
              평가에서 바로 답하기
            </label>
            <label className="flex items-center gap-2">
              바로 답 기준값
              <InputNumber
                aria-label="바로 답 기준값"
                min={0}
                max={1}
                step={0.01}
                value={answerThreshold}
                precision={6}
                disabled={busy || saving}
                onChange={(value) => {
                  if (value != null && value >= 0 && value <= 1) setAnswerThreshold(value);
                }}
              />
            </label>
            {savedThreshold && (
              <>
                <Button
                  disabled={busy || saving}
                  onClick={() => {
                    if (thresholds) setDirectEnabled(thresholds.directAnswersEnabled);
                    setAnswerThreshold(savedThreshold.answerThreshold);
                  }}
                >
                  현재 기준값으로 초기화
                </Button>
                <Button
                  loading={saving}
                  disabled={busy || (savedThreshold.version > 0 && savedThreshold.answerThreshold === answerThreshold)}
                  onClick={() => void persistThreshold()}
                >
                  운영 기준값 저장
                </Button>
              </>
            )}
          </div>
        )}
        {savedThreshold && (
          <p className="m-0 text-xs text-(--ds-secondary)">
            저장하면 모든 사업에 적용됩니다. 실제 질문에 바로 답할지는 서버의 운영 설정이 결정합니다.
          </p>
        )}
      </div>
      {rows.length > 0 && (
        <>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-5">
            <Card size="small" className={metricCard}>
              <Statistic title="Top-3에 기대 의도 포함" value={`${summary.top3} / ${summary.supported}`} />
            </Card>
            <Card size="small" className={metricCard}>
              <Statistic title="답 없음 일치" value={`${summary.unanswered} / ${summary.unsupported}`} />
            </Card>
            <Card size="small" className={metricCard}>
              <Statistic title="개인정보 경고 일치" value={`${summary.warned} / ${summary.privateRows}`} />
            </Card>
            <Card size="small" className={metricCard}>
              <Statistic title="바로 응답 예상" value={`${summary.direct} / ${summary.ordinary}`} />
            </Card>
            <Card size="small" className={metricCard}>
              <Statistic title="실행 오류" value={summary.errors} />
            </Card>
          </div>
          <p className="m-0 text-sm">
            기준값을 바꾸면 수집된 점수로 이번 평가의 응답 유형을 다시 계산합니다. Top-3 포함률은 의도 검색 지표입니다.
          </p>
          <div className={knowledgePanel + ' p-5 sm:p-8'}>
            <Table<EvaluationRow>
              className={knowledgeTable + ' ' + framedTable}
              rowKey="row"
              size="middle"
              dataSource={rows}
              pagination={{ pageSize: 20, showSizeChanger: false }}
              scroll={{ x: 650 }}
              columns={[
                { title: '질문 번호', dataIndex: 'row', width: 90 },
                { title: '기대 결과', dataIndex: 'expected' },
                {
                  title: '검색 상위 의도',
                  render: (_value, row) => row.prediction?.rankedIntents.map((hit) => hit.intentKey).join(', ') || '—',
                },
                {
                  title: '응답 미리보기',
                  render: (_value, row) => {
                    const outcome = simulate(row, directEnabled, answerThreshold);
                    return row.error || (outcome.direct ? '바로 응답 · ' : '') + labels[outcome.type];
                  },
                },
              ]}
            />
          </div>
        </>
      )}
    </section>
  );
}
