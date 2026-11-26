import assert from 'node:assert/strict';
import test from 'node:test';
import { templateDraft, compareTemplates, templateRevisions } from '../src/features/courses/templateVersions.ts';
const before = {
  id: 'template-7',
  version: 1,
  key: 'TPL-007',
  name: '예시 할 일 7',
  stage: '단계 2',
  areaId: 'area-1',
  base: 'END',
  offset: 0,
  needsReview: false,
  active: true,
};
const after = templateDraft(before);
test('버전 비교·과거 이력·변경 없음은 원본을 변경하지 않는다', () => {
  const previous = structuredClone(before);
  const draft = templateDraft(before);
  assert.equal(compareTemplates(before, draft).length, 2);
  assert.deepEqual(before, previous);
  assert.deepEqual(compareTemplates(before, before), []);
  assert.deepEqual(templateRevisions({ ...after, revisions: [before] }), [before, after]);
});
