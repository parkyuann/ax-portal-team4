import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, View, Provider;
before(async()=>{ server=await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'}); ({CourseRegistrationResultView:View}=await server.ssrLoadModule('/src/features/courses/CourseRegistrationResult.tsx')); ({DesignSystemProvider:Provider}=await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx')); });
after(async()=>{await server?.close();});
const task={id:'1',title:'예시 할 일',areaId:'area-1',baseLabel:'과정 종료일',baseDate:'2026-12-04',offset:-5,rawDate:'2026-11-29',dueDate:'2026-11-27',shiftedDays:2,reason:'일요일 · 토요일 → 직전 영업일 · 2일 당김',assignees:['예시 담당자 1']};
const course={name:'확인 과정',externalKey:'RESULT',startDate:'2026-10-09',endDate:'2026-12-04',orgUnitName:'조직 단위 1',lengthType:'SHORT',capacity:30,assignments:[],assignmentGroups:[],registrationTasks:[task]};
function render(state,extra={}) {return renderToStaticMarkup(createElement(Provider,null,createElement(View,{state,course,onRetry(){},detailHref:'/detail',listHref:'/list',...extra})));}
test('성공 결과에 등록 과정·원계산일·최종 기한·사유 및 상세 이동을 렌더링한다',()=>{const html=render('ready'); for(const text of ['확인 과정','2026.11.29','2026.11.27','2일 당김','href="/detail"','과정 상세로']) assert.ok(html.includes(text),text);});
test('로딩·조회 오류·생성 없음 상태를 구분한다',()=>{
 const loading=render('loading');assert.ok(loading.includes('role="status"'));assert.ok(!loading.includes('예시 할 일'));
 const error=render('error');assert.ok(error.includes('다시 시도'));assert.ok(!error.includes('마감일 계산 결과'));
 const empty=render('empty');assert.ok(empty.includes('생성된 할 일이 없습니다.'));assert.ok(empty.includes('href="/detail"'));assert.ok(!empty.includes('예시 할 일'));
 const missing=render('ready',{course:undefined,error:'등록 결과를 찾을 수 없습니다.'});assert.ok(missing.includes('등록 결과를 찾을 수 없습니다.'));assert.ok(!missing.includes('href="/detail"'));
});
