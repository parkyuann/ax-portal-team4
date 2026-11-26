import type { Task } from '../../tasks/types.ts';
export type AuditRow = {
  id: string;
  businessId: string;
  action: string;
  targetType: string;
  targetId: string;
  actorId: string | null;
  createdAt: string;
  org: string;
  area?: string;
  course?: string;
  source: string;
  changes: { field: string; before: string; after: string; valuesUnrecorded?: boolean }[];
  related?: string;
  reason: string;
};
const previewLabels = {
  COMPLETE: '완료 제출',
  CANCEL: '완료 취소',
  REVIEW: '리더 확인',
  UNREVIEW: '승인 해제',
  SCHEDULE: '일정 변경',
  ROLE: '권한 변경',
  DELETE: '삭제',
  APPROVE: '가입 승인',
  REJECT: '가입 거절',
};
const globalLabels = {
  USER_SIGNUP: '가입 신청',
  USER_APPROVE: '가입 승인',
  USER_REJECT: '가입 거절',
  USER_REAPPLY: '가입 재신청',
  USER_UPDATE: '사용자 권한 변경',
  IMPORT_APPLY: '가져오기 적용',
  HOLIDAY_CREATE: '휴무일 등록',
  HOLIDAY_UPDATE: '휴무일 수정',
  HOLIDAY_DELETE: '휴무일 삭제',
  HOLIDAY_REFRESH: '공휴일 갱신',
  HOLIDAY_API_REMOVE: '외부 공휴일 제거',
  API_CLIENT_CREATE: '서비스 토큰 발급',
  API_CLIENT_REVOKE: '서비스 토큰 폐기',
};
const businessLabels = {
  COURSE_CREATE: '과정 등록',
  COURSE_UPDATE: '과정 수정',
  TEMPLATE_CREATE: '템플릿 등록',
  TEMPLATE_UPDATE: '템플릿 수정',
  DOCUMENT_CREATE: '문서 등록',
  DOCUMENT_UPDATE: '문서 수정',
  DOCUMENT_DELETE: '문서 삭제',
  DOCUMENT_FILE_REPLACE: '문서 파일 교체',
  DOCUMENT_FILE_PURGE: '문서 파일 영구 삭제',
  BUSINESS_CREATE: '사업 등록',
  BUSINESS_UPDATE: '사업 수정',
  LOOKUP_CREATE: '기준 정보 등록',
  LOOKUP_UPDATE: '기준 정보 수정',
  QUESTION_LOG_UPDATE: '질문 기록 수정',
  INTENT_CREATE: '질문 의도 등록',
  INTENT_UPDATE: '질문 의도 수정',
  EXAMPLE_CREATE: '예시 질문 등록',
  EXAMPLE_UPDATE: '예시 질문 수정',
  QA_CREATE: 'Q&A 등록',
  QA_UPDATE: 'Q&A 수정',
};
export const auditActions = Object.keys({ ...globalLabels, ...businessLabels });
export const previewAuditActions = Object.keys(previewLabels);
export const auditLabels: Record<string, string> = { ...previewLabels, ...globalLabels, ...businessLabels };
export const isGlobalAuditAction = (action: string) => Object.hasOwn(globalLabels, action);
const safeId = (v: unknown): string => (typeof v === 'string' && /^[a-zA-Z0-9-]{1,80}$/.test(v) ? v : '식별값 비공개');
export const emptyAuditFilter = { from: '', to: '', action: '', org: '', actor: '', area: '', course: '' };
export function filterAudit(
  rows: AuditRow[],
  f: Omit<typeof emptyAuditFilter, 'area' | 'course'> & Partial<Pick<typeof emptyAuditFilter, 'area' | 'course'>>,
) {
  return rows.filter((r) => {
    const day = new Date(new Date(r.createdAt).getTime() + 9 * 3600000).toISOString().slice(0, 10);
    return (
      (!f.from || day >= f.from) &&
      (!f.to || day <= f.to) &&
      (!f.action || r.action === f.action) &&
      (!f.org || r.org === f.org) &&
      (!f.area || r.area === f.area) &&
      (!f.course || r.course === f.course) &&
      (r.actorId ?? '시스템').toLowerCase().includes(f.actor.trim().toLowerCase())
    );
  });
}
export function sortAudit(rows: AuditRow[]) {
  return [...new Map(rows.map((r) => [r.id, r])).values()].sort(
    (a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt) || a.id.localeCompare(b.id),
  );
}
export function taskAudit(tasks: Task[], businessId: string): AuditRow[] {
  return sortAudit(
    tasks.flatMap((task) =>
      (task.logs ?? [])
        .filter((log) => Number.isFinite(Date.parse(log.createdAt)))
        .map((log) => ({
          id: `task-${safeId(task.id)}-${safeId(log.id)}`,
          businessId,
          action: log.action,
          targetType: 'TASK',
          targetId: safeId(task.id),
          actorId: safeId(log.actor?.id),
          createdAt: log.createdAt,
          org: '조직 정보 없음',
          source: '기존 TaskEvent 목업',
          changes: [{ field: '처리', before: '이전 상태 미기록', after: auditLabels[log.action] ?? '처리 기록' }],
          reason: '자유 입력 사유는 민감정보 보호를 위해 표시·검색하지 않습니다.',
        })),
    ),
  );
}
export function userAudit(value: unknown, businessId: string): AuditRow[] {
  const history = (value as { history?: unknown[] } | null)?.history;
  if (!Array.isArray(history)) return [];
  return history.flatMap((item) => {
    const c = item as Record<string, unknown>;
    const action = ({ '권한 변경': 'ROLE', 승인: 'APPROVE', 거절: 'REJECT' } as Record<string, string>)[
      String(c.action)
    ];
    if (!action || typeof c.createdAt !== 'string' || !Number.isFinite(Date.parse(c.createdAt))) return [];
    return [
      {
        id: 'user-' + safeId(c.id),
        businessId,
        action,
        targetType: 'USER',
        targetId: safeId(c.targetId),
        actorId: '실행자 미기록',
        createdAt: c.createdAt,
        org: '조직 정보 없음',
        source: '기존 사용자 변경 목업 · 실행자 미기록',
        changes: [],
        reason: '기존 이름·메일·자유 입력 사유는 표시·검색하지 않습니다.',
      },
    ];
  });
}
export function auditExamples(businessId: string): AuditRow[] {
  if (businessId !== 'business-1') return [];
  return Array.from({ length: 14 }, (_, i) => ({
    id: 'example-' + i,
    businessId,
    action: ['SCHEDULE', 'ROLE', 'DELETE', 'CANCEL', 'UNREVIEW'][i % 5],
    targetType: i % 5 === 1 ? 'USER' : 'TASK',
    targetId: 'example-target-' + Math.floor(i / 5),
    actorId: i % 3 ? 'example-admin' : null,
    createdAt: new Date(Date.UTC(2026, 10, 10, 10, 14 - i)).toISOString(),
    org: '조직 단위 ' + ((i % 2) + 1),
    area: '영역 ' + ((i % 2) + 1),
    course: '과정 ' + ((i % 3) + 1),
    source: '독립 예시 · 서버 이력 아님',
    changes:
      i % 5 === 0
        ? [{ field: '마감일', before: '2026-11-12', after: '2026-11-13' }]
        : [
            {
              field: '상태',
              before: ['일정 유지', '담당자', '등록', '완료', '승인'][i % 5],
              after: ['일정 변경', '열람 전용', '삭제', '진행 중', '확인 대기'][i % 5],
            },
          ],
    related: i % 5 === 4 ? 'example-' + (i - 1) : undefined,
    reason: i % 5 === 3 || i % 5 === 4 ? '예시: 완료 취소에 따른 재검토' : '예시: 운영 정보 정정',
  }));
}
