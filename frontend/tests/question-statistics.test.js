import test from 'node:test';
import assert from 'node:assert/strict';
import { emptyQuestionFilter, filterQuestions, intentStatistics, kstDay, kstWeek, noAnswerTypes, questionCounts, questionExamples, questionRatio, weeklyStatistics } from '../src/dev/questionStatistics.ts';
test('교차 필터와 모든 집계의 합계', () => {
  const rows = filterQuestions(questionExamples('business-1'), 'business-1', { ...emptyQuestionFilter, org: '조직 단위 1', area: '영역 1', from: '2026-10-20', to: '2026-11-10' });
  assert.ok(rows.length > 0);
  assert.ok(rows.every(r => r.org === '조직 단위 1' && r.area === '영역 1'));
  const c = questionCounts(rows);
  assert.equal(c.total, c.answered + c.noAnswer);
  assert.equal(intentStatistics(rows).reduce((n,r) => n+r.total,0),c.total);
  assert.equal(weeklyStatistics(rows).reduce((n,r) => n+r.total,0),c.total);
  assert.equal(noAnswerTypes(rows).reduce((n,r) => n+r.count,0),c.noAnswer);
  assert.equal(filterQuestions(rows,'business-2',emptyQuestionFilter).length,0);
});
test('KST 자정과 월요일 주 경계', () => {
  assert.equal(kstDay('2026-11-08T14:59:59Z'),'2026-11-08');
  assert.equal(kstDay('2026-11-08T15:00:00Z'),'2026-11-09');
  assert.equal(kstWeek('2026-11-08T14:59:59Z'),'2026-11-02');
  assert.equal(kstWeek('2026-11-08T15:00:00Z'),'2026-11-09');
  const r={...questionExamples('business-1')[0],createdAt:'2026-11-08T15:00:00Z'};
  assert.equal(filterQuestions([r],'business-1',{...emptyQuestionFilter,from:'2026-11-09',to:'2026-11-09'}).length,1);
});
test('후보 중복 선택과 답 없음 중복을 질문 단위로 제거', () => {
  const r={...questionExamples('business-1')[0],resultType:'NO_ANSWER',noAnswer:true,candidatePresented:true,candidateSelected:false};
  const c=questionCounts([r,{...r,candidateSelected:true},{...r,candidateSelected:true}]);
  assert.deepEqual(c,{total:1,noAnswer:1,answered:0,intents:0,presented:1,selected:1});
});
test('빈 결과와 0 분모', () => {
  assert.equal(questionRatio(0,0),'산출 불가 (분모 0건)');
  assert.deepEqual(intentStatistics([]),[]);
  assert.equal(questionCounts([]).total,0);
  assert.equal(filterQuestions(questionExamples('business-1'),'business-1',{...emptyQuestionFilter,from:'2030-01-01'}).length,0);
});
test('TOP10 정렬·동률 및 분류 필터', () => {
  const r=questionExamples('business-1')[1];
  const rows=[{...r,id:'a',intent:'의도 02'},{...r,id:'b',intent:'의도 01'},{...r,id:'c',intent:'의도 03'},{...r,id:'d',intent:'의도 03'}];
  assert.deepEqual(intentStatistics(rows).map(r=>r.intent),['의도 03','의도 01','의도 02']);
  assert.equal(filterQuestions(rows,'business-1',{...emptyQuestionFilter,intent:'의도 03'}).length,2);
  const top=intentStatistics(questionExamples('business-1')).slice(0,10);
  assert.equal(top.length,10);
  assert.ok(top.every((r,i)=> !i || top[i-1].total>=r.total));
});
test('예시 데이터는 최소 필드만 보유하고 원문·사용자 필드 없음', () => {
  assert.deepEqual(Object.keys(questionExamples('business-1')[0]).sort(),['id','businessId','createdAt','org','area','intent','resultType','noAnswer','candidatePresented','candidateSelected'].sort());
  assert.deepEqual(questionExamples('business-2'),[]);
});
