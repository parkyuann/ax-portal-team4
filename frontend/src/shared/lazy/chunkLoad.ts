/** 지연 로딩한 화면 파일(청크)을 받지 못했을 때의 오류. */
export class ChunkLoadError extends Error {
  constructor(cause: unknown) {
    super('화면 파일을 불러오지 못했습니다.', { cause });
    this.name = 'ChunkLoadError';
  }
}

type ReloadStore = Pick<Storage, 'getItem' | 'setItem'>;

const reloadKey = 'lion-time:chunk-reload-at';
/** 이 시간 안에 이미 새로고침했으면 다시 새로고침하지 않고 오류 화면을 보여 준다(무한 새로고침 방지). */
export const chunkReloadWindowMs = 30_000;

function sessionStore(): ReloadStore | undefined {
  try {
    return typeof sessionStorage === 'undefined' ? undefined : sessionStorage;
  } catch {
    return undefined;
  }
}

/**
 * 배포 직후에는 열려 있던 화면이 지워진 옛 청크를 요청해 실패할 수 있다.
 * 한 번 새로고침해 새 index.html과 청크를 받는다. 최근에 이미 새로고침했거나 저장소를 쓸 수 없으면 하지 않는다.
 * 새로고침을 시작했으면 true를 돌려준다.
 */
export function reloadOnceForChunkError({
  now = Date.now(),
  store = sessionStore(),
  reload = () => location.reload(),
}: { now?: number; store?: ReloadStore; reload?: () => void } = {}) {
  if (!store) return false;
  const last = Number(store.getItem(reloadKey) ?? 0);
  if (now - last < chunkReloadWindowMs) return false;
  store.setItem(reloadKey, String(now));
  reload();
  return true;
}

/** import()를 감싸 실패를 ChunkLoadError로 바꾸고, 가능하면 1회 새로고침한다. */
export function loadChunk<T>(
  load: () => Promise<T>,
  reloadOnce: () => boolean = () => reloadOnceForChunkError(),
): () => Promise<T> {
  return () =>
    load().catch((error: unknown) => {
      // 새로고침 중에는 오류 화면이 잠깐 보이지 않도록 끝나지 않는 Promise로 Suspense를 유지한다.
      if (reloadOnce()) return new Promise<T>(() => {});
      throw new ChunkLoadError(error);
    });
}

/** 미리 받기는 실패해도 화면에 영향을 주지 않는다. 실제 진입 때 다시 받는다. */
export function preload(...loads: (() => Promise<unknown>)[]) {
  for (const load of loads) void load().catch(() => {});
}
