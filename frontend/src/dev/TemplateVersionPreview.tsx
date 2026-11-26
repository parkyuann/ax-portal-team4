import { StatusTag } from '../shared/design-system/index.ts';
import { useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Select, Table } from 'antd';
import { ConfirmDialog, FeedbackState } from '../shared/design-system/index.ts';
import { readPreviewCourses } from './coursePreviewStore.ts';
import { applyTemplatePlan, createApplyPlan, inspectTemplateTargets, type ApplyPlan, type ApplyPolicy } from './templateApply.ts';
import { compareTemplates, templateDraft, templateRevisions, type Template } from './templateVersions.ts';
import './template-version-preview.css';
import { coursePreviewUrl } from './coursePreview.ts';
import infoIcon from './template-version-assets/info.svg';

export function TemplateVersionPreview({ template, businessId, policy, onBack }: { template: Template; businessId: string; policy: ApplyPolicy; onBack: () => void }) {
  const revisions = templateRevisions(template);
  const draft = templateDraft(template);
  const versions = [...revisions, draft];
  const [baseVersion, setBaseVersion] = useState(revisions[0].version);
  const [targetVersion, setTargetVersion] = useState(draft.version);
  const before = versions.find(version => version.version === baseVersion)!;
  const after = versions.find(version => version.version === targetVersion)!;
  const [selection, setSelection] = useState<string[]>([]);
  const [plan, setPlan] = useState<ApplyPlan>();
  const [checked, setChecked] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const running = useRef(false);
  const [error, setError] = useState('');
  const [result, setResult] = useState<ReturnType<typeof applyTemplatePlan>>();
  const [reload, setReload] = useState(0);
  const failOnce = useRef(new URLSearchParams(location.search).get('templateApply') === 'error');
  let targets: ReturnType<typeof inspectTemplateTargets> = [];
  let readError = '';
  try { targets = inspectTemplateTargets(readPreviewCourses(sessionStorage), businessId, before, after, policy); }
  catch { readError = '반영 대상을 불러오지 못했습니다.'; }
  const diff = compareTemplates(before, after);
  const eligible = targets.filter(target => !target.reason);
  const selected = targets.filter(target => selection.includes(target.id));
  const resetPreview = () => { setPlan(undefined); setChecked(false); setError(''); setResult(undefined); };
  function changeVersion(value: number, base: boolean) {
    if (base) setBaseVersion(value); else setTargetVersion(value);
    setSelection([]); resetPreview();
  }
  function preview() {
    try {
      setPlan(createApplyPlan(sessionStorage, businessId, before, after, selection, policy));
      setChecked(false); setError(''); setResult(undefined);
    } catch (reason) { setError(reason instanceof Error ? reason.message : '미리보기를 만들지 못했습니다.'); }
  }
  async function apply() {
    if (running.current || !plan || !checked || result) return;
    running.current = true; setBusy(true); setError('');
    try {
      await new Promise(resolve => setTimeout(resolve, 650));
      if (failOnce.current) { failOnce.current = false; throw new Error('목업 적용 실패입니다. 선택과 미리보기를 유지했습니다. 다시 적용해 주세요.'); }
      const receipts = applyTemplatePlan(sessionStorage, plan);
      setResult(receipts); setConfirm(false); setReload(reload + 1);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '적용하지 못했습니다. 선택을 유지했습니다.');
      setConfirm(false);
    } finally { running.current = false; setBusy(false); }
  }
  const versionOptions = versions.map(version => ({ value: version.version, label: `v${version.version}${version === draft ? ' · 검토용 초안 (목업)' : ' · 저장된 버전'}` }));
  return <section className="template-version" aria-busy={busy}>
    <header className="template-version-heading"><div><h1>템플릿 버전·일괄 반영</h1><p className="ds-muted">{template.name}의 버전 차이와 연결 과정에 미치는 영향을 검토합니다.</p></div><StatusTag tone="progress">F32 · 권장</StatusTag></header>
    <Alert className="template-version-notice" type={result ? 'success' : 'warning'} showIcon icon={!result ? <img src={infoIcon} alt="" width="18" height="18" /> : undefined} title={result ? '선택 과정에 반영했습니다. 완료 기록과 등록 당시 스냅샷은 보존했습니다.' : '검토 화면입니다. 아직 과정에 반영하지 않았습니다. 완료·리더 확인된 할 일은 제외합니다.'} />
    <div className="template-version-pair">{['현재 사용 버전', '반영 대상 버전'].map((label, index) => <Card key={label} title={label}>
      <label htmlFor={`template-version-${index}`}>{index ? '비교 버전' : '기준 버전'}</label>
      <Select id={`template-version-${index}`} aria-label={index ? '비교 버전' : '기준 버전'} value={index ? targetVersion : baseVersion} options={versionOptions} disabled={busy || !!result} onChange={value => changeVersion(value, index === 0)} />
      <p className="ds-muted">{index ? '명시적 확인 후 선택 과정의 미완료 할 일만 반영' : `연결 과정 ${targets.filter(target => target.version && !['연결된 할 일 없음'].includes(target.reason)).length}개 · ${template.key}`}</p>
    </Card>)}</div>
    <Card title="버전 변경 비교" extra={`변경 ${diff.length}개`}>
      <Table rowKey="key" dataSource={diff} pagination={false} scroll={{ x: 520 }} locale={{ emptyText: <FeedbackState state="empty" title="변경 없음" description="내용이 같은 버전은 적용하지 않습니다." /> }} columns={[
        { title: '변경 항목', dataIndex: 'label' }, { title: `v${before.version}`, dataIndex: 'before' }, { title: `v${after.version}`, dataIndex: 'after' }, { title: '분류', dataIndex: 'kind', render: value => <StatusTag tone="progress">{value}</StatusTag> },
      ]} />
      <p className="ds-muted template-version-note">월 반복 구조 변경은 별도 검토 대상으로 제외합니다. 자동 저장·자동 반영하지 않습니다.</p>
    </Card>
    <div className="template-version-metrics">{[
      ['연결 과정', targets.length, '영향 검토 대상'], ['적용 가능', eligible.length, '과정 기준'], ['변경 검토', selected.reduce((sum, target) => sum + target.changes.length, 0), '선택한 할 일'], ['제외·보존', targets.reduce((sum, target) => sum + target.excluded.length, 0), '할 일 기준'],
    ].map(([label, count, note]) => <Card key={label}><span className="ds-muted">{label}</span><div><strong>{count}</strong><small className="ds-muted">{note}</small></div></Card>)}</div>
    {readError ? <Card><FeedbackState state="error" title={readError} onRetry={() => setReload(reload + 1)} /></Card> : <Card title="영향 과정 검토" extra={`전체 ${targets.length}개`}>
      <p className="ds-muted">{policy.statuses.includes('UPCOMING') ? '진행 중·개강 예정' : '진행 중'} 과정만 선택 가능합니다. 완료·확인된 할 일과 과정 한정 할 일은 보존합니다.</p>
      <Table rowKey="id" dataSource={targets} pagination={false} scroll={{ x: 800 }} rowSelection={{ selectedRowKeys: selection, onChange: keys => { setSelection(keys.map(String)); resetPreview(); }, getCheckboxProps: target => ({ disabled: !!target.reason || busy || !!result, 'aria-label': `${target.name} 선택` }) }}
        locale={{ emptyText: <FeedbackState state="empty" title="반영 대상 없음" description="현재 사업에 연결된 과정이 없습니다." /> }} columns={[
          { title: '과정', dataIndex: 'name' }, { title: '현재 버전', dataIndex: 'version' },
          { title: '변경 / 보존', render: (_, target) => `${target.changes.length} / ${target.excluded.length}` },
          { title: '검토 상태', render: (_, target) => <StatusTag tone={target.reason ? 'neutral' : 'success'}>{target.reason || '검토 완료'}</StatusTag> },
          { title: '영향 내용·제외 사유', render: (_, target) => target.reason || `미완료 ${target.changes.length}건 변경 예정` },
        ]} expandable={{ expandedRowRender: target => <ul>{target.excluded.map(item => <li key={item.task.id}>{item.task.title} · {item.reason}</li>)}{!target.excluded.length && <li>제외된 할 일 없음</li>}</ul> }} />
      {!eligible.length && targets.length > 0 && <Alert className="template-version-note" type="info" showIcon title="적용 가능한 대상이 없습니다." />}
      {!result && <div className="template-version-actions"><span className="ds-muted">선택 {selection.length}개 · 실제 반영 0건</span><Button disabled={busy} onClick={onBack}>반영 취소</Button><Button type="primary" disabled={!selection.length || busy || !diff.length} onClick={preview}>변경 내용 미리보기</Button></div>}
    </Card>}
    {plan && !result && <Card title="변경 내용 미리보기" extra={`선택 ${plan.targets.length}개 과정`}>
      <Table rowKey="key" pagination={false} scroll={{ x: 800 }} dataSource={plan.targets.flatMap(target => target.changes.map(change => ({ ...change, key: target.id + ':' + change.before.id, course: target.name })))} columns={[
        { title: '과정 / 할 일', render: (_, change) => <>{change.course}<br />{change.before.title} → {change.after.title}</> },
        { title: '기준일·오프셋', render: (_, change) => <>{change.before.baseDate ?? '없음'} / {change.before.offset}일 → {change.after.baseDate ?? '없음'} / {change.after.offset}일</> },
        { title: '마감일 영향', render: (_, change) => <>{change.before.dueDate ?? '없음'} → {change.after.dueDate ?? '없음'}<div className="ds-muted">원계산일 {change.after.rawDate ?? '없음'} · {change.after.shiftReason}</div></> },
        { title: '리더 확인·담당자', render: (_, change) => <>{change.before.needsReview ? '필요' : '선택 안 함'} → {change.after.needsReview ? '필요' : '선택 안 함'}<div>{change.before.assigneeName} → {change.after.assigneeName}</div></> },
        { title: '단계·영역·참고 문서', render: (_, change) => <>{change.before.stage} → {change.after.stage}<div>{change.before.area} → {change.after.area}</div><div>{change.before.documentId ?? '연결 없음'} → {change.after.documentId ?? '연결 없음'}</div></> },
      ]} />
      <p className="ds-muted">완료·확인 기록, 기존 로그, 등록 당시 데이터와 과정 한정 할 일은 그대로 유지됩니다.</p>
      <Checkbox checked={checked} disabled={busy} onChange={event => setChecked(event.target.checked)}>선택한 {plan.targets.length}개 과정의 변경 내용과 마감일 영향을 확인했습니다.</Checkbox>
      <div className="template-version-actions"><span className="ds-muted">최종 승인 전 · 실제 반영 0건</span><Button disabled={busy} onClick={() => { setPlan(undefined); setChecked(false); }}>선택으로 돌아가기</Button><Button type="primary" disabled={!checked || busy} loading={busy} onClick={() => setConfirm(true)}>선택 {plan.targets.length}개 과정 반영 승인</Button></div>
    </Card>}
    {error && <Alert role="alert" type="error" showIcon title={error} action={<Button disabled={busy} onClick={preview}>미리보기 다시 확인</Button>} />}
    {busy && <Alert role="status" type="info" showIcon title="변경 반영 중입니다. 잠시 기다려 주세요." />}
    {result && <Card title="적용 결과"><Alert type="success" showIcon title={`${result.length}개 과정 · ${result.reduce((sum, receipt) => sum + receipt.changes.length, 0)}개 할 일 반영 완료`} /><Table rowKey="id" pagination={false} dataSource={plan!.targets} columns={[
      { title: '과정', render: (_, target) => <a href={coursePreviewUrl(location.href, businessId, target.id).href}>{target.name}</a> }, { title: '적용 버전', render: () => `목업 v${after.version}` }, { title: '변경', render: (_, target) => `${target.changes.length}건` }, { title: '완료·기존 기록', render: () => '보존' },
    ]} /><div className="template-version-actions"><Button onClick={onBack}>템플릿으로 돌아가기</Button></div></Card>}
    <ConfirmDialog open={confirm} title="선택 과정에 템플릿 변경을 반영할까요?" confirmLabel="변경 적용" onCancel={() => setConfirm(false)} onConfirm={apply}>
      <p>{plan?.targets.length ?? 0}개 과정의 미완료 할 일만 v{after.version}로 변경합니다.</p><p>완료·확인된 할 일과 기존 처리 기록은 보존합니다. 목업 저장소에 반영됩니다.</p>
    </ConfirmDialog>
  </section>;
}
