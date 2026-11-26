// 역할별 메뉴 구성과 주소(view 파라미터)로 첫 화면을 고르는 규칙이다.
export type WorkspaceRole = 'admin' | 'leader' | 'assignee';
export type WorkspaceSection = 'home' | 'organization' | 'tasks' | 'documents' | 'settings';
export type MenuItem = { key: string; label: string };

export const homeMenus: Record<WorkspaceRole, MenuItem[]> = {
  assignee: [
    { key: 'home', label: '담당자 홈' },
    { key: 'tasks', label: '내 할 일' },
    { key: 'completed', label: '완료한 할 일' },
  ],
  leader: [
    { key: 'home', label: '리더 홈' },
    { key: 'review', label: '완료 확인' },
    { key: 'members', label: '팀 구성원' },
    { key: 'leader-approvals', label: '가입 승인' },
  ],
  admin: [
    { key: 'home', label: '관리자 홈' },
    { key: 'approvals', label: '가입 승인 대기' },
    { key: 'users', label: '사용자 권한' },
    { key: 'courses', label: '과정 관리' },
    { key: 'templates', label: '할 일 템플릿 관리' },
    { key: 'environment', label: '환경 설정' },
    { key: 'compliance', label: '이행 현황' },
    { key: 'audit', label: '감사 로그' },
    { key: 'reports', label: '리포트' },
    { key: 'chatbot', label: '챗봇 관리' },
    { key: 'statistics', label: '챗봇 질문 통계' },
    { key: 'question-logs', label: '답 없음 질문 처리' },
    { key: 'knowledge', label: '지식 관리' },
    { key: 'guidelines', label: '가이드라인 문서 목록' },
  ],
};
export const sectionLabels: Record<WorkspaceSection, string> = {
  home: '홈',
  organization: '사용자',
  tasks: '업무',
  documents: '문서',
  settings: '설정',
};
export const otherMenus: Record<Exclude<WorkspaceSection, 'home'>, MenuItem[]> = {
  tasks: [{ key: 'tasks', label: '과정별 할 일' }],
  organization: [{ key: 'members', label: '구성원' }],
  documents: [{ key: 'documents', label: '문서 목록' }],
  settings: [{ key: 'preferences', label: '환경 설정' }],
};
export const leaderViews = ['home', 'review', 'members', 'leader-approvals', 'documents'];
const adminViews = [
  'courses',
  'templates',
  'users',
  'approvals',
  'csv-import',
  'task-review',
  'environment',
  'compliance',
  'audit',
  'statistics',
  'question-logs',
  'knowledge',
  'guidelines',
  'reports',
  'chatbot',
];
// 관리자 하위 화면을 사이드 메뉴의 어느 항목으로 표시할지 정한다.
export const adminMenuGroups: Record<string, string> = {
  approvals: 'users',
  audit: 'compliance',
  reports: 'compliance',
  chatbot: 'statistics',
  'csv-import': 'courses',
  'task-review': 'courses',
  guidelines: 'statistics',
  'question-logs': 'statistics',
  knowledge: 'statistics',
};

export function leaderSection(menu: string): WorkspaceSection {
  return menu === 'documents'
    ? 'documents'
    : menu === 'review'
      ? 'tasks'
      : ['members', 'leader-approvals'].includes(menu)
        ? 'organization'
        : 'home';
}

export function initialSection(role: WorkspaceRole, view: string | null): WorkspaceSection {
  if (role !== 'admin' && view === 'preferences') return 'settings';
  return role === 'leader' ? leaderSection(view ?? '') : 'home';
}

export function initialMenu(role: WorkspaceRole, view: string | null) {
  if (role !== 'admin' && view === 'preferences') return 'preferences';
  const allowed = role === 'leader' ? leaderViews.slice(1) : role === 'admin' ? adminViews : ['tasks', 'completed'];
  return view && allowed.includes(view) ? view : 'home';
}

export function resolveChatScreen(role: WorkspaceRole, path: string) {
  const key = path.slice(1).replace(/\/$/, '');
  if (key === 'documents') return role === 'admin' ? 'guidelines' : 'documents';
  if (role === 'assignee' && key === 'my-tasks') return 'tasks';
  if (role === 'leader' && key === 'tasks') return 'review';
  if (role === 'leader' && key === 'organization') return 'members';
  return homeMenus[role].find((item) => item.key === key)?.key;
}
