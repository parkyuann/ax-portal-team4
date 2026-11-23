import test from 'node:test';
import assert from 'node:assert/strict';
import { validateDelegation } from '../src/shared/layout/accountTypes.ts';

test('delegation requires an available candidate and an ordered period', () => {
  const candidates = [{ id: 'allowed' }];
  const draft = { delegateId: 'allowed', startDate: '2026-11-18', endDate: '2026-11-20', reason: '' };
  assert.equal(validateDelegation(draft, candidates), null);
  assert.ok(validateDelegation({ ...draft, delegateId: 'unknown' }, candidates));
  assert.ok(validateDelegation({ ...draft, startDate: '' }, candidates));
  assert.ok(validateDelegation({ ...draft, endDate: '2026-11-17' }, candidates));
  assert.equal(validateDelegation({ ...draft, endDate: draft.startDate }, candidates), null);
});
