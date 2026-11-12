import test from 'node:test';
import assert from 'node:assert/strict';
import { issueToken, readTokens, revokeToken, maskedToken } from '../src/dev/serviceTokenMock.ts';
const store = () => { const data = new Map(); return { getItem: k => data.get(k) ?? null, setItem: (k, v) => data.set(k, v), data }; };
const input = { name: '토큰 1', businessIds: ['business-1'], organization: '전체 조직', area: '영역 1' };
test('잘못된 저장 데이터는 읽기 오류로 처리하고 발급·폐기 시 덮어쓰지 않는다', () => {
 const seed = store(); const row = issueToken(seed, input);
 const cases = [{}, [null], [{...row, businessIds:null}], [{...row, scope:'WRITE'}],
  [{...row, createdAt:'invalid'}], [{...row, lastUsedAt:'invalid'}],
  [{...row, token:true}], [{...row, hash:true}], [row,row]];
 for (const value of cases) {
  const s=store(); const saved=JSON.stringify(value); s.setItem('preview-service-tokens-v1',saved);
  assert.throws(()=>readTokens(s), /형식/);
  assert.throws(()=>issueToken(s,input)); assert.throws(()=>revokeToken(s,row.id,'교체',true));
  assert.equal(s.getItem('preview-service-tokens-v1'),saved);
 }
});
test('발급 메타데이터 저장·재조회, 원문·해시 없음, 다른 사업 범위 보존', () => {
 const s = store(); const a = issueToken(s, input); const b = issueToken(s, {...input, businessIds:['business-2']});
 assert.equal(readTokens(s).length, 2); assert.equal(a.scope, 'READ'); assert.equal(a.lastUsedAt, null);
 assert.match(maskedToken(a), /••••/); assert.ok(!JSON.stringify([...s.data]).includes('MOCK_ONLY_NOT_VALID_FOR_AUTH'));
 assert.equal('token' in a, false); assert.equal('hash' in a, false); assert.deepEqual(readTokens(s).find(r=>r.id===b.id).businessIds,['business-2']);
});
test('발급 실패·입력 오류는 기존 데이터와 입력 보존', () => {
 const s = store(); issueToken(s,input); const before = readTokens(s); const original = structuredClone(input);
 assert.throws(()=>issueToken(s,input,true), /실패/); assert.deepEqual(input,original); assert.deepEqual(readTokens(s),before);
 for(const values of [{...input,name:' '},{...input,businessIds:[]},{...input,businessIds:['unknown']}]) assert.throws(()=>issueToken(s,values));
});
test('폐기 확인·사유 필수, 실패 보존, 선택 항목만 폐기, 반복 폐기 구분', () => {
 const s = store(); const a=issueToken(s,input); const b=issueToken(s,input); const before=readTokens(s);
 assert.throws(()=>revokeToken(s,a.id,' ',true)); assert.throws(()=>revokeToken(s,a.id,'교체',false)); assert.throws(()=>revokeToken(s,a.id,'교체',true,true),/실패/); assert.deepEqual(readTokens(s),before);
 assert.equal(revokeToken(s,a.id,' 교체 ',true),'revoked'); assert.equal(readTokens(s).find(r=>r.id===a.id).reason,'교체'); assert.deepEqual(readTokens(s).find(r=>r.id===b.id),b);
 assert.equal(revokeToken(s,a.id,'교체',true),'already-revoked'); assert.throws(()=>revokeToken(s,'missing','교체',true),/찾을/);
});
