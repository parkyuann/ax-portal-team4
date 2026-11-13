import assert from 'node:assert/strict';
import test from 'node:test';
import { inspectTemplateTargets, createApplyPlan, applyTemplatePlan } from '../src/dev/templateApply.ts';
import { templateDraft, compareTemplates, templateRevisions } from '../src/dev/templateVersions.ts';
import { readPreviewCourses, savePreviewCourse } from '../src/dev/coursePreviewStore.ts';
import { courseTasks } from '../src/dev/courseDetailTasks.ts';
const before = { id:'template-7', version:1, key:'TPL-007', name:'예시 할 일 7', stage:'단계 2', areaId:'area-1', base:'END', offset:0, needsReview:false, active:true };
const after = templateDraft(before);
const policy = { statuses:['ONGOING'] };
function setup() {
  const values = new Map();
  return { values, storage: { getItem:key=>values.get(key)??null, setItem:(key,value)=>values.set(key,value) } };
}
test('버전 비교·과거 이력·변경 없음은 원본을 변경하지 않는다',()=>{
  const previous = structuredClone(before);const draft=templateDraft(before);
  assert.equal(compareTemplates(before,draft).length,2);
  assert.deepEqual(before,previous);assert.deepEqual(compareTemplates(before,before),[]);
  assert.deepEqual(templateRevisions({...after,revisions:[before]}),[before,after]);
});
test('대상 조회·선택·미리보기는 무변경이고 사업·버전·상태와 완료 제외 사유를 표시한다',()=>{
  const {storage,values}=setup();const courses=readPreviewCourses(storage);
  const targets=inspectTemplateTargets(courses,'business-1',before,after,policy);
  assert.equal(targets.filter(t=>!t.reason).length,3);
  assert.equal(targets.find(t=>t.id==='course-4').reason,'개강 예정 과정');
  assert.equal(targets.find(t=>t.id==='course-7').reason,'종료된 과정');
  assert.equal(inspectTemplateTargets(courses,'business-2',before,after,policy).length,0);
  const completed=inspectTemplateTargets(courses,'business-1',{...before,id:'template-1'},{...after,id:'template-1'},policy)[0];
  assert.equal(completed.reason,'완료된 할 일만 있음');assert.match(completed.excluded[0].reason,/기록/);
  const plan=createApplyPlan(storage,'business-1',before,after,['course-1','course-2'],policy);
  assert.equal(plan.targets.length,2);assert.equal(values.size,0);
  assert.throws(()=>createApplyPlan(storage,'business-1',before,after,[],policy));
  assert.throws(()=>createApplyPlan(storage,'business-1',before,after,['course-4'],policy));
  assert.ok(inspectTemplateTargets(courses,'business-1',before,before,policy).every(t=>t.reason));
  assert.ok(inspectTemplateTargets(courses,'business-1',before,{...after,base:'CYCLE_END'},policy).every(t=>t.reason));
});
test('적용 결과는 선택 과정만 변경하고 완료·로그·일회성·등록 스냅샷을 보존하며 중복 적용하지 않는다',()=>{
  const {storage}=setup();const original=structuredClone(readPreviewCourses(storage));
  original[0].oneOffTasks=[{id:'one-off',source:'one-off',stage:'단계 2',title:'보존',status:'완료 · 승인',course:'과정 1',area:'영역 1',dueDate:'2026-10-01',logs:[]}];
  original[0].templateTaskOverrides={'generated-7':{...courseTasks(original[0])[6],logs:[{id:'old',action:'CANCEL',memo:'보존'}]}};
  storage.setItem('itlab.course-preview.v1',JSON.stringify(original));
  const plan=createApplyPlan(storage,'business-1',before,after,['course-1','course-2'],policy);
  const receipts=applyTemplatePlan(storage,plan);assert.equal(receipts.length,2);
  const rows=readPreviewCourses(storage);
  assert.deepEqual(rows.slice(2),original.slice(2));assert.deepEqual(rows[0].oneOffTasks,original[0].oneOffTasks);
  assert.deepEqual(rows[0].registrationTasks,original[0].registrationTasks);
  const tasks=courseTasks(rows[0]);const previous=courseTasks(original[0]);
  assert.deepEqual(tasks.slice(0,6),previous.slice(0,6));assert.deepEqual(tasks[6].logs,previous[6].logs);
  assert.equal(tasks[6].offset,-2);assert.equal(tasks[6].needsReview,true);
  assert.equal(rows[0].totalTasks,original[0].totalTasks);assert.equal(rows[0].completedTasks,original[0].completedTasks);
  const saved=storage.getItem('itlab.course-preview.v1');applyTemplatePlan(storage,plan);assert.equal(storage.getItem('itlab.course-preview.v1'),saved);
  assert.equal(inspectTemplateTargets(rows,'business-1',before,after,policy)[0].reason,'이미 적용한 버전');
});
test('저장 실패·오래된 미리보기는 전체 무변경이며 같은 선택으로 재시도한다',()=>{
  const {storage}=setup();const plan=createApplyPlan(storage,'business-1',before,after,['course-1','course-2'],policy);
  const failing={...storage,setItem(){throw new Error('실패');}};
  assert.throws(()=>applyTemplatePlan(failing,plan),/실패/);assert.equal(storage.getItem('itlab.course-preview.v1'),null);
  assert.equal(applyTemplatePlan(storage,plan).length,2);
  const next={...after,version:3,offset:-3};const second=createApplyPlan(storage,'business-1',after,next,['course-1','course-2'],policy);
  const rows=readPreviewCourses(storage);rows[1].version++;storage.setItem('itlab.course-preview.v1',JSON.stringify(rows));
  const saved=storage.getItem('itlab.course-preview.v1');assert.throws(()=>applyTemplatePlan(storage,second),/변경/);assert.equal(storage.getItem('itlab.course-preview.v1'),saved);
});
test('후속 W14 수정은 W19 적용·이력·W16 조회를 유지한다',()=>{
  const {storage}=setup();const plan=createApplyPlan(storage,'business-1',before,after,['course-1'],policy);applyTemplatePlan(storage,plan);
  const course=readPreviewCourses(storage)[0];
  const result=savePreviewCourse(storage,{businessId:'business-1',courseId:course.id,patch:{version:course.version,name:'변경 과정'}});
  assert.equal(result.status,200);const saved=readPreviewCourses(storage)[0];
  assert.deepEqual(saved.templateApplications,course.templateApplications);assert.deepEqual(saved.templateTaskOverrides,course.templateTaskOverrides);
  assert.equal(courseTasks(saved)[6].offset,-2);
});
test('사용자 확정 W19 범위는 개강 예정도 허용하고 종료는 제외한다',()=>{
  const {storage}=setup();const approved={statuses:['ONGOING','UPCOMING']};
  const targets=inspectTemplateTargets(readPreviewCourses(storage),'business-1',before,after,approved);
  assert.equal(targets.filter(target=>!target.reason).length,6);
  assert.equal(targets.find(target=>target.id==='course-7').reason,'종료된 과정');
  const plan=createApplyPlan(storage,'business-1',before,after,['course-4','course-5'],approved);
  assert.equal(applyTemplatePlan(storage,plan).length,2);
  assert.equal(courseTasks(readPreviewCourses(storage)[3])[6].templateVersion,'목업 v2');
  assert.throws(()=>createApplyPlan(storage,'business-1',before,after,['course-7'],approved));
});
