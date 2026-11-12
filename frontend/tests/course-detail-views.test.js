import test, {before,after} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'vite';
import {createElement} from 'react';
import {renderToStaticMarkup} from 'react-dom/server';
let server,View,Provider,course;
before(async()=>{server=await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'});({CourseDetail:View}=await server.ssrLoadModule('/src/features/courses/CourseDetail.tsx'));({DesignSystemProvider:Provider}=await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));course=(await server.ssrLoadModule('/src/dev/coursePreviewStore.ts')).seedCourses[0];});
after(async()=>{await server?.close();});
function render(state, result={status:200,course}){return renderToStaticMarkup(createElement(Provider,null,createElement(View,{result,state,listHref:'/list',editHref:'/edit',onRetry(){},onSave:async()=>course})));}
test('W16 상세·단계·등록 필수 항목과 목록·수정 이동을 렌더링한다',()=>{const html=render('ready');for(const text of ['과정 상세·단계','운영 단계','단계 1','단계 2','단계 3','할 일명','담당자','마감일','리더 확인 필요','메모','할 일 추가','href="/list"','href="/edit"','예시 할 일'])assert.ok(html.includes(text),text);});
test('로딩·조회 오류·할 일 없음·403·404 상태를 구분한다',()=>{assert.ok(render('loading').includes('role="status"'));assert.ok(!render('loading').includes('예시 할 일'));assert.ok(render('error').includes('다시 시도'));assert.ok(!render('error').includes('할 일 추가'));assert.ok(render('empty').includes('할 일이 없습니다.'));assert.ok(render('empty').includes('할 일 추가'));assert.ok(render('ready',{status:403}).includes('접근할 권한'));assert.ok(render('ready',{status:404}).includes('과정을 찾을 수 없습니다.'));});
