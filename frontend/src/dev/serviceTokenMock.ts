export type ServiceToken = { id: string; name: string; businessIds: string[]; scope: 'READ'; status: 'ACTIVE' | 'REVOKED'; createdAt: string; createdBy: string; lastUsedAt: string | null };
type Store = Pick<Storage, 'getItem' | 'setItem'>;
const key = 'preview-service-tokens-v1';
export function readTokens(storage: Store): ServiceToken[] {
  const saved = storage.getItem(key);
  if (!saved) return [];
  const rows: unknown = JSON.parse(saved);
  const allowed = new Set(['id', 'name', 'businessIds', 'organization', 'area', 'scope', 'status', 'createdAt', 'createdBy', 'lastUsedAt', 'reason']);
  if (!Array.isArray(rows) || rows.some(row => !row || typeof row !== 'object'
    || Object.keys(row).some(field => !allowed.has(field))
    || typeof row.id !== 'string' || typeof row.name !== 'string'
    || !Array.isArray(row.businessIds) || !row.businessIds.length
    || row.businessIds.some((id: unknown) => id !== 'business-1' && id !== 'business-2')
    || row.scope !== 'READ' || !['ACTIVE', 'REVOKED'].includes(row.status)
    || typeof row.createdAt !== 'string' || !Number.isFinite(Date.parse(row.createdAt))
    || typeof row.createdBy !== 'string'
    || (row.lastUsedAt !== null && (typeof row.lastUsedAt !== 'string' || !Number.isFinite(Date.parse(row.lastUsedAt))))
    )
    || new Set(rows.map(row => row.id)).size !== rows.length) {
    throw new Error('저장된 토큰 메타데이터의 형식이 올바르지 않습니다.');
  }
  return rows;
}
export function issueToken(storage: Store, input: Pick<ServiceToken, 'name' | 'businessIds'>, fail = false): ServiceToken {
  if (!input.name.trim() || input.name.trim().length > 200 || !input.businessIds.length || input.businessIds.some(id => !['business-1', 'business-2'].includes(id))) throw new Error('이름과 허용 사업을 확인해 주세요.');
  if (fail) throw new Error('발급에 실패했습니다. 입력을 유지했습니다. 다시 시도해 주세요.');
  const row: ServiceToken = { id: crypto.randomUUID(), name: input.name.trim(), businessIds: [...input.businessIds], scope: 'READ', status: 'ACTIVE', createdAt: new Date().toISOString(), createdBy: '예시 관리자', lastUsedAt: null };
  storage.setItem(key, JSON.stringify([row, ...readTokens(storage)]));
  return row;
}
export function revokeToken(storage: Store, id: string, confirmed: boolean, fail = false): 'revoked' | 'already-revoked' {
  const rows = readTokens(storage);
  const row = rows.find(item => item.id === id);
  if (!row) throw new Error('토큰을 찾을 수 없습니다. 목록을 다시 확인해 주세요.');
  if (row.status === 'REVOKED') return 'already-revoked';
  if (!confirmed) throw new Error('중단 영향을 확인해 주세요.');
  if (fail) throw new Error('폐기에 실패했습니다. 기존 토큰은 유지됩니다.');
  storage.setItem(key, JSON.stringify(rows.map(item => item.id === id ? { ...item, status: 'REVOKED' } : item)));
  return 'revoked';
}
