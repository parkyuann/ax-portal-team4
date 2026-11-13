import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Modal, Select, Table, Tag } from 'antd';
import { applyTransfer, exportConfiguration, kindLabels, prepareTransfer, transferKinds } from './settingsTransfer.ts';
import type { Decisions, TransferKind, TransferPlan } from './settingsTransfer.ts';
import './settings-transfer-preview.css';
const businesses = [{ value:'business-1',label:'사업 1' },{ value:'business-2',label:'사업 2' }];
export function SettingsTransferPreview({ businessId }: {businessId: string}) {
  const [kind,setKind] = useState<TransferKind>('templates');
  const [target,setTarget] = useState(businessId);
  const [format,setFormat] = useState('json');
  const [file,setFile] = useState<File>();
  const fileInput = useRef<HTMLInputElement>(null);
  const [plan,setPlan] = useState<TransferPlan>();
  const [decisions,setDecisions] = useState<Decisions>({});
  const [checked,setChecked] = useState(false);
  const [confirm,setConfirm] = useState(false);
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const [notice,setNotice] = useState('');
  const lock = useRef(false);
  const alive = useRef(true);
  const failOnce = useRef(new URLSearchParams(location.search).get('settingsSave') === 'error');
  useEffect(() => {alive.current=true; return () => {alive.current=false;};},[]);
  const conflicts = plan?.rows.filter(row => row.verdict === '충돌') ?? [];
  const unresolved = conflicts.filter(row => !['keep','replace'].includes(decisions[row.key])).length;
  const changes = plan?.rows.filter(row => row.verdict === '추가' || (row.verdict === '충돌' && decisions[row.key] === 'replace')).length ?? 0;
  function clear() {setPlan(undefined);setDecisions({});setChecked(false);setConfirm(false);setError('');setNotice('');}
  function cancel() {if(lock.current)return;clear();setFile(undefined);if(fileInput.current)fileInput.current.value='';}
  async function preview() {
    if (!file || lock.current) return;
    lock.current=true;setBusy(true);clear();
    try {
      if(!/\.json$/i.test(file.name)) throw new Error('개발용 JSON 파일만 지원합니다. CSV 규격은 협의 중입니다.');
      if(!file.size)throw new Error('빈 파일입니다.');
      if(file.size>2*1024*1024)throw new Error('개발용 JSON은 2 MB 이하여야 합니다.');
      const text=await file.text();
      if(alive.current)setPlan(prepareTransfer(sessionStorage,text,kind,target));
    } catch(cause) {if(alive.current)setError(cause instanceof Error ? cause.message : '파일을 읽지 못했습니다.');}
    finally {lock.current=false;if(alive.current)setBusy(false);}
  }
  function download() {
    if(lock.current)return;
    setError('');setNotice('');
    let url: string | undefined;
    try {
      const text=exportConfiguration(sessionStorage,kind,businessId);
      url=URL.createObjectURL(new Blob([text],{type:'application/json;charset=utf-8'}));
      const link=document.createElement('a');link.href=url;link.download=`mock-config-${kind}-${businessId}.json`;link.click();
      setNotice('JSON 다운로드를 요청했습니다. 브라우저의 다운로드 목록을 확인해 주세요.');
    } catch(cause) {setError(cause instanceof Error ? cause.message : '내보내기에 실패했습니다.');}
    finally {if(url)window.setTimeout(()=>URL.revokeObjectURL(url!),1000);}
  }
  async function apply() {
    if(lock.current||!plan||!checked||unresolved||!changes)return;
    lock.current=true;setBusy(true);setError('');
    try {
      await new Promise(resolve=>setTimeout(resolve,350));
      if(!alive.current)return;
      const fail=failOnce.current;failOnce.current=false;
      applyTransfer(sessionStorage,plan,decisions,checked,fail);
      setNotice(`${target === 'business-1' ? '사업 1' : '사업 2'} · ${kindLabels[kind]} 변경 ${changes}건을 적용했습니다. ${kind === 'settings' ? '공통 휴일은 모든 사업에 적용됩니다.' : '다른 사업은 변경하지 않았습니다.'}`);
      setPlan(undefined);setChecked(false);setConfirm(false);setFile(undefined);if(fileInput.current)fileInput.current.value='';
    } catch(cause) {setError(cause instanceof Error ? cause.message : '적용에 실패했습니다.');setConfirm(false);setChecked(false);}
    finally {lock.current=false;if(alive.current)setBusy(false);}
  }
  return <div className="settings-transfer-preview">
    <Alert type="info" showIcon title="개발용 설정 이관 · formatVersion=1 JSON 제안 규약입니다. 실제 API·DB 복원은 수행하지 않습니다." description="파일 선택·미리보기는 데이터를 변경하지 않습니다. 인증정보·세션·서비스 토큰·사용자 목록·과정·업무 데이터는 이관 대상에서 제외합니다." />
    {error&&<Alert type="error" showIcon title={error}/>} {notice&&<Alert type="success" showIcon title={notice}/>}
    <div className="settings-transfer-columns"><Card title="설정 내보내기"><label className="settings-transfer-label">설정 항목 (내보내기·가져오기 공통)</label><Select aria-label="설정 항목" disabled={busy} value={kind} onChange={value=>{cancel();setKind(value);}} options={transferKinds.map(value=>({value,label:kindLabels[value]}))}/>
      <p>내보내기 범위: 현재 {businessId==='business-1'?'사업 1':'사업 2'}</p>
      <label className="settings-transfer-label">파일 형식</label><Select aria-label="내보내기 형식" value={format} disabled={busy} onChange={setFormat} options={[{value:'json',label:'JSON · 개발용 왕복 규약'},{value:'csv',label:'CSV · 규격 협의 중'}]}/>
      {format==='csv'&&<Alert type="warning" title="kind별 CSV 스키마는 미확정입니다. 기존 과정 CSV 가져오기는 과정 관리에서 이용하세요."/>}
      <Button type="primary" disabled={busy||format!=='json'} onClick={download}>JSON 다운로드</Button>
      <p className="ds-muted">템플릿은 최신 설정만 내보내며 수행자·문서 연결·버전 이력은 제외합니다. 추가된 의도·Q&A는 후속 지식 관리 화면에서 재사용할 공유 목업입니다.</p>
    </Card><Card title="설정 가져오기"><label className="settings-transfer-label">대상 사업</label><Select aria-label="가져오기 대상 사업" value={target} disabled={busy} options={businesses} onChange={value=>{clear();setTarget(value);}}/>
      <input ref={fileInput} type="file" accept=".json,application/json" disabled={busy} aria-label="설정 JSON 파일" onChange={e=>{clear();setFile(e.target.files?.[0]);}}/>
      <p>{file ? `${file.name} · ${file.size} bytes` : '선택한 파일 없음'}</p><div className="ds-row"><Button loading={busy} disabled={!file} onClick={()=>void preview()}>가져오기 미리보기</Button><Button disabled={busy} onClick={cancel}>파일 선택 취소</Button></div>
      <p className="ds-muted">2 MB·10,000건은 개발용 제한입니다. 공통 휴일 설정은 대상 사업과 관계없이 모든 사업에 영향을 줍니다. 목록 → 템플릿, 의도 → Q&A 순서로 가져오세요.</p>
    </Card></div>
    <Card title="변경·충돌 검토" extra={plan ? `현재 ${plan.currentCount} / 파일 ${plan.fileCount} / 추가 ${plan.rows.filter(r=>r.verdict==='추가').length} / 유지 ${plan.rows.filter(r=>r.verdict==='유지').length} / 충돌 ${conflicts.length} / 변경 선택 ${changes} / 미해결 ${unresolved}` : '미리보기 전 · 데이터 변경 없음'}>
      {!plan ? <p className="ds-muted">파일을 선택하고 미리보기를 실행하면 현재 값·파일 값·차이와 참조 오류를 확인할 수 있습니다.</p> : <><p>대상: {target==='business-1'?'사업 1':'사업 2'} · {kindLabels[kind]} · 삭제 없음. 파일에 없는 현재 항목은 유지합니다.</p><Table rowKey="key" dataSource={plan.rows} pagination={{pageSize:5,showSizeChanger:false}} scroll={{x:800}} columns={[
        {title:'키',dataIndex:'key'}, {title:'판정',render:(_,row)=><Tag color={row.verdict==='충돌'?'orange':undefined}>{row.verdict}</Tag>},
        {title:'현재 값',render:(_,row)=><pre>{row.current ? JSON.stringify(row.current,null,2) : '없음'}</pre>},
        {title:'가져올 값',render:(_,row)=><pre>{JSON.stringify(row.incoming,null,2)}</pre>},
        {title:'검토 상태',render:(_,row)=>row.verdict==='충돌'?<Select aria-label={`${row.key} 충돌 해결`} disabled={busy} value={decisions[row.key]} placeholder="선택 필요" onChange={value=>{setDecisions({...decisions,[row.key]:value});setChecked(false);}} options={[{value:'keep',label:'현재 값 유지'},{value:'replace',label:'파일 값 적용'}]}/>:row.verdict==='추가'?'추가 예정':'현재 값 유지'},
      ]}/><Checkbox disabled={busy||!!unresolved||!changes} checked={checked} onChange={e=>setChecked(e.target.checked)}>대상 사업·충돌 해결·변경 영향을 확인했습니다. 공휴일·회사 휴무일 변경 시 미완료 할 일의 마감은 다시 계산되고, 템플릿 변경도 미완료 할 일에 적용됩니다. 완료된 할 일은 바뀌지 않습니다. 자동 반영은 API 연동 시 적용 예정입니다.</Checkbox><div className="ds-row"><Button danger type="primary" disabled={busy||!checked||!!unresolved||!changes} onClick={()=>setConfirm(true)}>최종 확인</Button><Button disabled={busy} onClick={cancel}>취소 · 무변경</Button></div></>}
    </Card>
    <Modal title="설정 변경 최종 확인" open={confirm} okText="설정 적용" cancelText="돌아가기" confirmLoading={busy} cancelButtonProps={{disabled:busy}} closable={!busy} mask={{closable:!busy}} onCancel={()=>{if(!lock.current)setConfirm(false);}} onOk={()=>void apply()}><p>{target==='business-1'?'사업 1':'사업 2'} · {kindLabels[kind]} 변경 {changes}건을 적용합니다.</p><p>검토 후 데이터가 바뀌었으면 적용을 중단합니다. 공통 휴일 변경은 모든 사업에 영향을 줍니다. 미완료 할 일의 마감은 다시 계산되고, 템플릿 변경도 미완료 할 일에 적용됩니다. 완료된 할 일은 바뀌지 않습니다. 자동 반영은 API 연동 시 적용 예정입니다.</p></Modal>
  </div>;
}

