import test from 'node:test';
import assert from 'node:assert/strict';
import { applyTransfer, exportConfiguration, prepareTransfer, transferKinds } from '../src/dev/settingsTransfer.ts';
import { readConfiguration, configurationKey, readConfigurationTemplates } from '../src/dev/configurationStore.ts';
import { readHolidays, writeHoliday } from '../src/dev/holidayMock.ts';
const store = () => { const data=new Map(); return {data,getItem:k=>data.get(k)??null,setItem:(k,v)=>data.set(k,v)}; };
const bundle = (s,kind,edit) => {const value=JSON.parse(exportConfiguration(s,kind,'business-1'));edit?.(value.records);return JSON.stringify(value);};
test('각 kind의 동일 환경 왕복은 무변경이며 다른 사업 이관에서 참조를 유지한다',()=>{
 const s=store();
 for(const kind of transferKinds) {
  const text=exportConfiguration(s,kind,'business-1');const before=JSON.stringify([...s.data]);
  const same=prepareTransfer(s,text,kind,'business-1');assert.ok(same.rows.every(r=>r.verdict==='유지'));assert.equal(JSON.stringify([...s.data]),before);assert.throws(()=>applyTransfer(s,same,{},true),/변경/);
  const other=prepareTransfer(s,text,kind,'business-2');
  if(other.rows.some(r=>r.verdict!=='유지')) applyTransfer(s,other,Object.fromEntries(other.rows.filter(r=>r.verdict==='충돌').map(r=>[r.key,'replace'])),true);
 }
 const state=readConfiguration(s);assert.equal(state.templates['business-2'][0].key,'TPL-001');assert.equal(state.qa['business-2'][0].intentKey,state.intents['business-2'][0].key);assert.equal(state.lists['business-2'].find(r=>r.type==='business').key,'business-2');
});
test('충돌·최종 확인·중복 적용·검토 후 변경을 검사한다',()=>{
 const s=store();const p=prepareTransfer(s,bundle(s,'templates',rows=>rows[0].offset=3),'templates','business-1');
 assert.equal(p.rows[0].verdict,'충돌');assert.equal(s.data.size,0);assert.throws(()=>applyTransfer(s,p,{},true),/충돌/);assert.throws(()=>applyTransfer(s,p,{'TPL-001':'replace'},false),/확인/);assert.throws(()=>applyTransfer(s,p,{'TPL-001':'keep'},true),/변경/);
 applyTransfer(s,p,{'TPL-001':'replace'},true);assert.equal(readConfigurationTemplates(s,'business-1')[0].offset,3);assert.equal(readConfigurationTemplates(s,'business-1')[0].version,2);assert.throws(()=>applyTransfer(s,p,{'TPL-001':'replace'},true),/이미/);
 const stale=prepareTransfer(s,bundle(s,'templates',rows=>rows[0].offset=5),'templates','business-1');writeHoliday(s,{date:'2026-12-24',name:'휴무'});const before=JSON.stringify([...s.data]);assert.throws(()=>applyTransfer(s,stale,{'TPL-001':'replace'},true),/검토 후/);assert.equal(JSON.stringify([...s.data]),before);
});
test('미리보기·취소·저장 실패는 원본 보존, 적용은 단일 쓰기이며 다른 저장소는 보존한다',()=>{
 const s=store();s.setItem('preview-service-tokens-v1','private-metadata');s.setItem('itlab.course-preview.v1','course-data');const before=JSON.stringify([...s.data]);
 const p=prepareTransfer(s,bundle(s,'settings',rows=>rows.push({key:'holiday-new',date:'2026-12-24',name:'휴무',source:'MANUAL'})),'settings','business-1');assert.equal(JSON.stringify([...s.data]),before);assert.throws(()=>applyTransfer(s,p,{},true,true),/보존/);assert.equal(JSON.stringify([...s.data]),before);
 const failing={getItem:s.getItem,setItem(){throw new Error('QuotaExceeded');}};assert.throws(()=>applyTransfer(failing,p,{},true),/Quota/);assert.equal(JSON.stringify([...s.data]),before);
 let writes=0;applyTransfer({getItem:s.getItem,setItem(k,v){writes++;s.setItem(k,v);}},p,{},true);assert.equal(writes,1);assert.ok(readHolidays(s).some(r=>r.id==='holiday-new'));assert.equal(s.getItem('itlab.course-preview.v1'),'course-data');assert.equal(s.getItem('preview-service-tokens-v1'),'private-metadata');
});
test('빈·손상·미지원·중복·알 수 없는 필드·참조·민감값을 거절한다',()=>{
 const s=store();for(const text of ['', 'garbage', 'null', '[]', '{}',JSON.stringify({formatVersion:2,kind:'templates',exportedAt:new Date().toISOString(),records:[]})])assert.throws(()=>prepareTransfer(s,text,'templates','business-1'));
 for(const edit of [rows=>rows.push({...rows[0]}),rows=>rows[0].token=true,rows=>rows[0].areaId='missing',rows=>rows[0].name='name@example.com',rows=>rows[0].offset=1.1])assert.throws(()=>prepareTransfer(s,bundle(s,'templates',edit),'templates','business-1'));
 assert.throws(()=>prepareTransfer(s,bundle(s,'qa',rows=>rows[0].intentKey='missing'),'qa','business-1'),/의도/);assert.throws(()=>prepareTransfer(s,bundle(s,'settings',rows=>rows.push({...rows[0],key:'new'})),'settings','business-1'),/날짜/);assert.equal(s.data.size,0);
});
test('허용 필드만 내보내고 기존 저장소는 읽기만 한다',()=>{
 const s=store();const old=readConfiguration(s).templates['business-1'][0];s.setItem('itlab.template-preview.v1.business-1',JSON.stringify([{...old,performer:'제외 항목',documentId:'doc-1',token:true}]));s.setItem('ax-preview-holidays-v1',JSON.stringify([{id:'h1',date:'2026-12-24',name:'휴무',source:'MANUAL'}]));const before=JSON.stringify([...s.data]);
 const out=JSON.parse(exportConfiguration(s,'templates','business-1'));for(const field of ['performer','documentId','token','revisions','version'])assert.equal(field in out.records[0],false,field);assert.equal(readHolidays(s)[0].id,'h1');assert.equal(JSON.stringify([...s.data]),before);assert.equal(s.getItem(configurationKey),null);
});
test('선택 필드 초기화도 왕복 후 유지가 되며 기존 수행자·문서 연결은 보존한다',()=>{
 const s=store();const old=readConfiguration(s).templates['business-1'][0];s.setItem('itlab.template-preview.v1.business-1',JSON.stringify([{...old,tags:['예시'],system:'시스템 1',performer:'예시 역할',documentId:'doc-1'}]));
 const text=bundle(s,'templates',rows=>{delete rows[0].tags;delete rows[0].system;});const p=prepareTransfer(s,text,'templates','business-1');applyTransfer(s,p,{'TPL-001':'replace'},true);
 const current=readConfigurationTemplates(s,'business-1')[0];assert.deepEqual(current.tags,[]);assert.equal(current.system,'');assert.equal(current.performer,'예시 역할');assert.equal(current.documentId,'doc-1');assert.equal(prepareTransfer(s,text,'templates','business-1').rows[0].verdict,'유지');
});
