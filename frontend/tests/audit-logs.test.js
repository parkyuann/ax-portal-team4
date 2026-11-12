import test from 'node:test';
import assert from 'node:assert/strict';
import { auditExamples, emptyAuditFilter, filterAudit, sortAudit, taskAudit, userAudit } from '../src/dev/auditLogs.ts';
test('KST 날짜 경계와 교차 필터', () => {
 const r = {...auditExamples('business-1')[0], createdAt:'2026-11-10T15:00:00Z'};
 assert.equal(filterAudit([r], {...emptyAuditFilter, from:'2026-11-11', to:'2026-11-11', action:r.action, org:r.org, actor:'시스템'}).length,1);
 assert.equal(filterAudit([r], {...emptyAuditFilter, to:'2026-11-10'}).length,0);
 assert.deepEqual(auditExamples('business-2'),[]);
});
test('최신순과 동일 시각 ID 정렬, 중복 원본 제외', () => {
 const rows=auditExamples('business-1');
 assert.equal(sortAudit([...rows,...rows]).length,14);
 const a={...rows[0],id:'a'},b={...rows[0],id:'b'};
 assert.deepEqual(sortAudit([b,a]).map(r=>r.id),['a','b']);
});
test('완료 취소와 승인 해제 예시를 독립 연관 기록으로 보존', () => {
 const rows=auditExamples('business-1');
 const unreview=rows.find(r=>r.action==='UNREVIEW');
 assert.equal(rows.find(r=>r.id===unreview.related).action,'CANCEL');
});
test('TaskEvent의 reviewedAt을 별도 이력으로 중복 생성하지 않고 자유 입력을 제외', () => {
 const rows=taskAudit([{id:'task-1',title:'private',course:'private',area:'private',status:'완료',logs:[{id:'event-1',action:'COMPLETE',actor:{id:'user-1',name:'private'},createdAt:'2026-11-10T00:00:00Z',memo:'secret-token',reviewedAt:'2026-11-10T01:00:00Z',password:'secret-token'}]}],'business-1');
 assert.equal(rows.length,1);
 assert.ok(!JSON.stringify(rows).includes('secret-token'));
 assert.ok(!JSON.stringify(rows).includes('private'));
});
test('사용자 이력의 레거시 시각 제외·민감 필드 제외', () => {
 const rows=userAudit({history:[{id:'old',action:'승인',at:'26. 11. 10.'},{id:'new',action:'권한 변경',createdAt:'2026-11-10T00:00:00Z',targetId:'user-1',name:'private',reason:'secret',token:'secret'}]},'business-1');
 assert.equal(rows.length,1);assert.equal(rows[0].action,'ROLE');assert.ok(!JSON.stringify(rows).includes('secret'));assert.equal(rows[0].actorId,'실행자 미기록');
});
