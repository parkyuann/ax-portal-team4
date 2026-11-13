import test,{before,after} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'vite';
import {createElement} from 'react';
import {renderToStaticMarkup} from 'react-dom/server';
let server,View,Provider,scenario='ready';
before(async()=>{
 globalThis.sessionStorage={getItem:()=>null,setItem(){}};
 globalThis.location={search:'',href:'http://localhost/workspace?view=environment'};
 server=await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'});
 ({HolidayPreview:View}=await server.ssrLoadModule('/src/dev/HolidayPreview.tsx'));
 ({DesignSystemProvider:Provider}=await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async()=>{await server?.close();delete globalThis.sessionStorage;delete globalThis.location;});
function render(state){location.search='?holidayState='+state;return renderToStaticMarkup(createElement(Provider,null,createElement(View)));}
test('등록 사유 입력과 현재 적용 범위를 표시한다',()=>{const html=render('ready');assert.ok(html.includes('등록 사유'));assert.ok(html.includes('textarea'));assert.ok(html.includes('적용 범위'));assert.ok(html.includes('사업 전체'));});
test('W20 목록·출처·입력·수정·삭제·미리보기와 미연동 안내',()=>{const html=render('ready');for(const value of ['공휴일·휴무일 목록','공휴일','회사 휴무일','API 예시','수동 등록','조회 전용','휴무일 등록','수정','삭제','기한 조정 미리보기','2026-10-08','API 미연동'])assert.ok(html.includes(value),value);});
test('조회 로딩·오류·빈 결과에서도 회사휴무일 입력을 제공한다',()=>{for(const [state,text] of [['loading','불러오는 중'],['error','다시 시도'],['empty','조회 결과가 없습니다.']]){const html=render(state);assert.ok(html.includes(text));assert.ok(html.includes('휴무일 등록'));assert.ok(!html.includes('회사 지정 휴무 1'));}});

