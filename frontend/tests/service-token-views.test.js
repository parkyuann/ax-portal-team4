import test, {before, after} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'vite';
import {createElement} from 'react';
import {renderToStaticMarkup} from 'react-dom/server';
let server, View, Provider;
before(async () => {
 globalThis.location = {search:'',href:'http://localhost/workspace?view=environment'};
 server = await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'});
 ({ServiceTokenPreview:View} = await server.ssrLoadModule('/src/dev/ServiceTokenPreview.tsx'));
 ({DesignSystemProvider:Provider} = await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async () => { await server?.close(); delete globalThis.location; });
function render(state) { location.search = '?tokenState='+state; return renderToStaticMarkup(createElement(Provider,null,createElement(View,{businessId:'business-1'}))); }
test('W21 빈 목록·읽기 전용 발급·보안 계약 안내·목업 한계', () => {
 const html=render('empty');
 for(const label of ['현재 사업에 발급된 토큰이 없습니다.','서비스 토큰 발급','허용 사업 Scope','READ','실제 인증 테스트 결과가 아닙니다.']) assert.ok(html.includes(label),label);
 for (const label of ['조직 Scope', '영역 Scope', 'MOCK_ONLY_NOT_VALID_FOR_AUTH_']) assert.ok(!html.includes(label), label);
});
test('조회 로딩·오류는 빈 상태와 구분하며 입력 폼을 표시한다', () => {
 for(const [state,label] of [['loading','불러오는 중'],['error','다시 시도']]) { const html=render(state); assert.ok(html.includes(label)); assert.ok(html.includes('토큰명')); assert.ok(!html.includes('현재 사업에 발급된 토큰이 없습니다.')); }
});
