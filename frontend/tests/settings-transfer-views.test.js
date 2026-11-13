import test,{before,after} from 'node:test';
import assert from 'node:assert/strict';
import {createServer} from 'vite';
import {createElement} from 'react';
import {renderToStaticMarkup} from 'react-dom/server';
let server,View,Provider;
before(async()=>{
 globalThis.location=new URL('http://localhost/workspace?view=environment');
 server=await createServer({server:{middlewareMode:true,hmr:false,ws:false},appType:'custom'});
 ({SettingsTransferPreview:View}=await server.ssrLoadModule('/src/dev/SettingsTransferPreview.tsx'));
 ({DesignSystemProvider:Provider}=await server.ssrLoadModule('/src/shared/design-system/DesignSystemProvider.tsx'));
});
after(async()=>{await server?.close();delete globalThis.location;});
test('W24는 선택·내보내기·가져오기·검토 단계를 제공하고 적용은 미리보기 전 표시하지 않는다',()=>{
 const html=renderToStaticMarkup(createElement(Provider,null,createElement(View,{businessId:'business-1'})));
 for(const label of ['설정 내보내기','설정 가져오기','가져오기 대상 사업','설정 JSON 파일','JSON 다운로드','가져오기 미리보기','파일 선택 취소','변경·충돌 검토','데이터 변경 없음','formatVersion=1','실제 API·DB 복원은 수행하지 않습니다.','공통 휴일'])assert.ok(html.includes(label),label);
 assert.ok(!html.includes('설정 적용'));assert.ok(!html.includes('최초 공개 토큰 원문'));
});
