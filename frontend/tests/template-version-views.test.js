import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'vite';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
let server, VersionView, ListView, Provider;
const template = { id:'template-1', version:1, key:'TPL-001', name:'예시 할 일 1', stage:'단계 1', areaId:'area-1', base:'START', offset:0, needsReview:false, active:true };
const values=new Map();
before(async()=>{
  globalThis.location=new URL('http://localhost/workspace?view=templates');
  globalThis.sessionStorage={getItem:key=>values.get(key)??null,setItem:(key,value)=>values.set(key,value)};
  server=await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'});
  ({TemplateVersionPreview:VersionView}=await server.ssrLoadModule('/src/dev/TemplateVersionPreview.tsx'));
  ({TemplatePreview:ListView}=await server.ssrLoadModule('/src/dev/TemplatePreview.tsx'));
  ({DesignSystemProvider:Provider}=await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async()=>{await server?.close();delete globalThis.location;delete globalThis.sessionStorage;});
function render(props={}) {return renderToStaticMarkup(createElement(Provider,null,createElement(VersionView,{template,businessId:'business-1',policy:{statuses:['ONGOING','UPCOMING']},onBack(){},...props})));}
test('기존 목록에서 W19 진입을 제공하고 비교·대상·제외 사유와 미적용 상태를 렌더링한다',()=>{
  const list=renderToStaticMarkup(createElement(Provider,null,createElement(ListView,{businessId:'business-1'})));
  assert.ok(list.includes('버전 비교·일괄 반영'));
  const html=render();for(const text of ['템플릿 버전·일괄 반영','현재 사용 버전','반영 대상 버전','버전 변경 비교','영향 과정 검토','완료된 할 일만 있음','종료된 과정','검토 완료','실제 반영 0건','변경 내용 미리보기']) assert.ok(html.includes(text),text);
  assert.equal(values.size,0);assert.ok(!html.includes('적용 결과'));
});
test('대상 없음·조회 실패는 적용 성공과 구분하고 원본을 쓰지 않는다',()=>{
  assert.ok(render({businessId:'business-2'}).includes('반영 대상 없음'));
  values.set('itlab.course-preview.v1','invalid');
  assert.ok(render().includes('반영 대상을 불러오지 못했습니다.'));
  assert.equal(values.get('itlab.course-preview.v1'),'invalid');values.clear();
});
