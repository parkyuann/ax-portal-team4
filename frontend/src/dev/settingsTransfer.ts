import { businessIds, readConfiguration, writeConfiguration } from './configurationStore.ts';
import type { ConfigurationStorage } from './configurationStore.ts';
import type { Configuration } from './configurationSeeds.ts';
import { validHolidayDate } from './holidayMock.ts';
import type { Template } from './templateVersions.ts';
export const transferKinds = ['templates', 'lists', 'settings', 'intents', 'qa'] as const;
export type TransferKind = typeof transferKinds[number];
export const kindLabels: Record<TransferKind, string> = { templates: '템플릿', lists: '사업·영역·조직 목록', settings: '설정값 (공통 휴일)', intents: '의도·예시 질문', qa: 'Q&A' };
type Row = Record<string, unknown> & { key: string };
export type TransferDiff = { key: string; verdict: '추가' | '유지' | '충돌'; current?: Row; incoming: Row };
export type TransferPlan = { id: string; baseline: string; kind: TransferKind; businessId: string; rows: TransferDiff[]; fileCount: number; currentCount: number };
export type Decisions = Record<string, 'keep' | 'replace'>;
const templateFields = ['key','name','stage','areaId','base','offset','offsetLong','offsetShort','needsReview','active','tags','system'];
const schemas: Record<TransferKind, string[]> = { templates: templateFields, lists:['key','type','name'], settings:['key','date','name','source','reason'], intents:['key','name','examples'], qa:['key','intentKey','question','answer'] };
const allowedText = (value: unknown, max = 2000): value is string => typeof value === 'string' && !!value.trim() && value.length <= max && !/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(value);
const stringArray = (value: unknown) => Array.isArray(value) && value.length <= 100 && value.every(item => allowedText(item));
function error(message: string): never { throw new Error(message); }
function checkRows(kind: TransferKind, input: unknown): Row[] {
  if (!Array.isArray(input) || input.length > 10000) error('records는 10,000건 이하의 배열이어야 합니다. (개발용 제한)');
  const seen = new Set<string>();
  return input.map((value, index) => {
    const invalid = () => error(`${index + 1}행: 허용 필드·자료형·필수값을 확인해 주세요.`);
    if (!value || typeof value !== 'object' || Array.isArray(value) || Object.keys(value).some(key => !schemas[kind].includes(key))) invalid();
    const row = value as Row;
    if (!allowedText(row.key, 80) || !/^[A-Za-z0-9_$.-]+$/.test(row.key)) invalid();
    if (['__proto__','constructor','prototype'].includes(row.key)) invalid();
    if (seen.has(row.key)) error(`${index + 1}행: 중복 키입니다.`); seen.add(row.key);
    if (kind !== 'qa' && !allowedText(row.name, 200)) invalid();
    if (kind === 'templates') {
      if (!allowedText(row.stage, 100) || !allowedText(row.areaId, 80) || !['START','END','CYCLE_END','ALWAYS'].includes(String(row.base)) || !Number.isInteger(row.offset) || Math.abs(Number(row.offset)) > 3660 || typeof row.needsReview !== 'boolean' || typeof row.active !== 'boolean') invalid();
      for (const field of ['offsetLong','offsetShort']) if (row[field] != null && (!Number.isInteger(row[field]) || Math.abs(Number(row[field])) > 3660)) invalid();
      if (row.base === 'ALWAYS' && (row.offset !== 0 || row.offsetLong != null || row.offsetShort != null)) invalid();
      if (row.tags !== undefined && !stringArray(row.tags)) invalid();
      if (row.system !== undefined && (typeof row.system !== 'string' || row.system.length > 200)) invalid();
      row.offsetLong ??= null; row.offsetShort ??= null; row.tags ??= []; row.system ??= '';
    }
    if (kind === 'lists' && (!['business','area','organization'].includes(String(row.type)) || (row.type === 'business' && row.key !== '$business'))) invalid();
    if (kind === 'settings' && (!validHolidayDate(String(row.date)) || !['API','MANUAL'].includes(String(row.source)) || (row.reason !== undefined && (typeof row.reason !== 'string' || row.reason.length > 500)))) invalid();
    if (kind === 'settings') row.reason ??= '';
    if (kind === 'intents' && !stringArray(row.examples)) invalid();
    if (kind === 'qa' && (!allowedText(row.intentKey,80) || !allowedText(row.question) || !allowedText(row.answer,10000))) invalid();
    // Structural allowlists exclude auth/session/user fields. Known credential/email forms are rejected too.
    for (const text of JSON.stringify(row).matchAll(/MOCK_ONLY_NOT_VALID_FOR_AUTH_|Bearer\s|[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}/gi)) { if (text) error(`${index + 1}행: 인증정보·이메일 형태의 값은 이관할 수 없습니다.`); }
    return Object.fromEntries(schemas[kind].filter(field => row[field] !== undefined).map(field => [field,row[field]])) as Row;
  });
}
export function configurationRecords(state: Configuration, kind: TransferKind, businessId: string): Row[] {
  if (!businessIds.includes(businessId)) error('지원하지 않는 대상 사업입니다.');
  let rows: unknown[];
  switch (kind) {
    case 'templates': rows = state.templates[businessId].map(row => Object.fromEntries(templateFields.filter(field => (row as unknown as Row)[field] !== undefined).map(field => [field, (row as unknown as Row)[field]]))); break;
    case 'settings': rows = state.settings.map(({id, ...row}) => ({key:id, ...row})); break;
    case 'lists': rows = state.lists[businessId].map(row => ({...row, key:row.type === 'business' ? '$business' : row.key})); break;
    default: rows = state[kind][businessId];
  }
  return checkRows(kind,rows);
}
function validateReferences(state: Configuration, businessId: string) {
  const areas = new Set(state.lists[businessId].filter(row => row.type === 'area').map(row => row.key));
  if (state.templates[businessId].some(row => !areas.has(row.areaId))) error('템플릿이 참조하는 영역 키를 먼저 가져와 주세요.');
  const intents = new Set(state.intents[businessId].map(row => row.key));
  if (state.qa[businessId].some(row => !intents.has(row.intentKey))) error('Q&A가 참조하는 의도 키를 먼저 가져와 주세요.');
  if (new Set(state.settings.map(row => row.date)).size !== state.settings.length) error('서로 다른 휴일 키가 같은 날짜를 사용합니다. 충돌을 해결해 주세요.');
}
export function exportConfiguration(storage: ConfigurationStorage, kind: TransferKind, businessId: string): string {
  const state = readConfiguration(storage);
  validateReferences(state,businessId);
  return JSON.stringify({formatVersion:1,kind,exportedAt:new Date().toISOString(),records:configurationRecords(state,kind,businessId)},null,2);
}
export function prepareTransfer(storage: ConfigurationStorage, text: string, kind: TransferKind, businessId: string): TransferPlan {
  if (!text.trim()) error('빈 파일입니다.');
  if (new TextEncoder().encode(text).length > 2 * 1024 * 1024) error('개발용 JSON은 2 MB 이하여야 합니다.');
  let bundle: Record<string,unknown>;
  try { bundle = JSON.parse(text.replace(/^\uFEFF/,'')); } catch { error('JSON 파일이 손상되었습니다.'); }
  if (!bundle || typeof bundle !== 'object' || Array.isArray(bundle) || Object.keys(bundle).some(key => !['formatVersion','kind','exportedAt','records'].includes(key)) || bundle.formatVersion !== 1 || bundle.kind !== kind || !allowedText(bundle.exportedAt) || !Number.isFinite(Date.parse(bundle.exportedAt))) error('지원하지 않는 kind·버전·묶음 형식입니다.');
  const incoming = checkRows(kind,bundle.records);
  const state = readConfiguration(storage);
  const current = configurationRecords(state,kind,businessId);
  const rows: TransferDiff[] = incoming.map(row => { const before = current.find(item => item.key === row.key); return {key:row.key,current:before,incoming:row,verdict:!before ? '추가' : JSON.stringify(before) === JSON.stringify(row) ? '유지' : '충돌'}; });
  const plan: TransferPlan = {id:crypto.randomUUID(),baseline:JSON.stringify(state),kind,businessId,rows,fileCount:incoming.length,currentCount:current.length};
  // Preview validates the proposed complete result without writing any storage.
  buildResult(state,plan,Object.fromEntries(rows.filter(row => row.verdict === '충돌').map(row => [row.key,'replace'])));
  return plan;
}
function buildResult(state: Configuration, plan: TransferPlan, decisions: Decisions): Configuration {
  const next = structuredClone(state);
  const current = configurationRecords(state,plan.kind,plan.businessId);
  for (const row of plan.rows) {
    if (row.verdict === '충돌' && !['keep','replace'].includes(decisions[row.key])) error('미해결 충돌이 있습니다. 각 행을 검토해 주세요.');
    if (row.verdict === '유지' || (row.verdict === '충돌' && decisions[row.key] === 'keep')) continue;
    const index = current.findIndex(item => item.key === row.key);
    if (index >= 0) current[index] = row.incoming; else current.push(row.incoming);
  }
  // Revalidate even externally supplied plans/decisions before serializing.
  const records = checkRows(plan.kind,current);
  if (plan.kind === 'templates') next.templates[plan.businessId] = records.map(row => {
    const old = state.templates[plan.businessId].find(item => item.key === row.key);
    const unchanged = old && JSON.stringify(configurationRecords({...state,templates:{...state.templates,[plan.businessId]:[old]}},'templates',plan.businessId)[0]) === JSON.stringify(row);
    return unchanged ? old : { ...old, ...row, id:old?.id ?? crypto.randomUUID(), version:old ? old.version + 1 : 1, revisions:old ? [...(old.revisions ?? []), Object.fromEntries(Object.entries(old).filter(([key]) => key !== 'revisions'))] : [] } as Template;
  });
  else if (plan.kind === 'settings') next.settings = records.map(({key,...row}) => ({...row,id:key})) as Configuration['settings'];
  else if (plan.kind === 'lists') next.lists[plan.businessId] = records.map(row => ({...row,key:row.type === 'business' ? plan.businessId : row.key})) as Configuration['lists'][string];
  else if (plan.kind === 'intents') next.intents[plan.businessId] = records as Configuration['intents'][string];
  else next.qa[plan.businessId] = records as Configuration['qa'][string];
  validateReferences(next,plan.businessId);
  return next;
}
export function applyTransfer(storage: ConfigurationStorage, plan: TransferPlan, decisions: Decisions, confirmed: boolean, fail = false) {
  const state = readConfiguration(storage);
  if (!confirmed) error('대상과 변경 영향을 확인해 주세요.');
  if (state.applied.includes(plan.id)) error('이미 적용한 미리보기입니다.');
  if (JSON.stringify(state) !== plan.baseline) error('검토 후 설정이 변경되었습니다. 미리보기를 다시 생성해 주세요.');
  if (plan.rows.some(row => row.verdict === '충돌' && !['keep','replace'].includes(decisions[row.key]))) error('미해결 충돌이 있습니다. 각 행을 검토해 주세요.');
  if (!plan.rows.some(row => row.verdict === '추가' || (row.verdict === '충돌' && decisions[row.key] === 'replace'))) error('적용할 변경이 없습니다.');
  const next = buildResult(state,plan,decisions);
  if (JSON.stringify(next) === JSON.stringify(state)) error('적용할 변경이 없습니다.');
  if (fail) error('설정을 저장하지 못했습니다. 기존 데이터는 보존됩니다.');
  next.applied.push(plan.id);
  writeConfiguration(storage,next);
}
