import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  ChunkLoadError,
  chunkReloadWindowMs,
  loadChunk,
  preload,
  reloadOnceForChunkError,
} from '../src/shared/lazy/chunkLoad.ts';

function memoryStore() {
  const values = new Map();
  return { getItem: (key) => values.get(key) ?? null, setItem: (key, value) => values.set(key, value) };
}

test('청크 로드 실패 때 처음 한 번만 새로고침하고, 짧은 시간 안의 반복 실패는 새로고침하지 않는다', () => {
  const store = memoryStore();
  let reloads = 0;
  const reload = () => reloads++;
  assert.equal(reloadOnceForChunkError({ now: 1_000_000, store, reload }), true);
  assert.equal(reloadOnceForChunkError({ now: 1_000_000 + chunkReloadWindowMs - 1, store, reload }), false);
  assert.equal(reloads, 1);
  // 시간이 지나 다시 배포된 경우에는 다시 한 번 새로고침한다.
  assert.equal(reloadOnceForChunkError({ now: 1_000_000 + chunkReloadWindowMs, store, reload }), true);
  assert.equal(reloads, 2);
});

test('저장소를 쓸 수 없으면 새로고침하지 않는다(무한 새로고침 방지)', () => {
  let reloads = 0;
  assert.equal(reloadOnceForChunkError({ store: undefined, reload: () => reloads++ }), false);
  assert.equal(reloads, 0);
});

test('새로고침하지 않는 청크 실패는 원인을 담은 ChunkLoadError로 바뀐다', async () => {
  const cause = new TypeError('Failed to fetch dynamically imported module');
  const load = loadChunk(
    () => Promise.reject(cause),
    () => false,
  );
  await assert.rejects(load, (error) => error instanceof ChunkLoadError && error.cause === cause);
});

test('새로고침을 시작하면 오류 화면 대신 로딩 상태를 유지한다', async () => {
  const load = loadChunk(
    () => Promise.reject(new Error('chunk')),
    () => true,
  );
  const result = await Promise.race([
    load().then(
      () => 'settled',
      () => 'rejected',
    ),
    new Promise((r) => setTimeout(() => r('pending'), 20)),
  ]);
  assert.equal(result, 'pending');
});

test('성공한 청크는 그대로 돌려주고, 미리 받기 실패는 밖으로 던지지 않는다', async () => {
  assert.deepEqual(
    await loadChunk(
      () => Promise.resolve({ ok: true }),
      () => true,
    )(),
    { ok: true },
  );
  preload(() => Promise.reject(new Error('offline')));
  await new Promise((r) => setTimeout(r, 0));
});

test('로그인 화면 코드는 워크스페이스 화면을 정적으로 가져오지 않는다', () => {
  const authApp = readFileSync(new URL('../src/features/auth/AuthApp.tsx', import.meta.url), 'utf8');
  const workspace = readFileSync(new URL('../src/features/workspace/WorkspacePage.tsx', import.meta.url), 'utf8');
  assert.doesNotMatch(authApp, /from '\.\.\/workspace\/(Viewer)?WorkspacePage\.tsx'/);
  for (const screen of [
    'admin/AdminScreen',
    'leader/LeaderWorkspace',
    'leader/LeaderDocuments',
    'assignee/AssigneeWorkspace',
  ]) {
    assert.doesNotMatch(workspace, new RegExp(`from '\\.\\./${screen}\\.tsx'`));
  }
});
