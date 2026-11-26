import { preload } from '../../shared/lazy/chunkLoad.ts';

// 로그인 화면 청크에 워크스페이스 코드가 섞이지 않도록 역할별 화면을 따로 받는다.
// 같은 import 함수를 React.lazy와 미리 받기에 함께 써서, 브라우저가 한 번만 내려받게 한다.
export const loadWorkspacePage = () => import('./WorkspacePage.tsx');
export const loadViewerWorkspace = () => import('./ViewerWorkspacePage.tsx');
export const loadAdminScreen = () => import('../admin/AdminScreen.tsx');
export const loadLeaderWorkspace = () => import('../leader/LeaderWorkspace.tsx');
export const loadLeaderDocuments = () => import('../leader/LeaderDocuments.tsx');
export const loadAssigneeWorkspace = () => import('../assignee/AssigneeWorkspace.tsx');

type ServerRole = 'ADMIN' | 'LEADER' | 'ASSIGNEE' | 'VIEWER' | string;

/** 로그인·세션 확인 직후 역할 화면을 미리 받아 WorkspacePage → 역할 화면 순서의 대기를 없앤다. */
export function preloadWorkspace(role: ServerRole | undefined) {
  if (!role) return;
  if (role === 'VIEWER') return preload(loadViewerWorkspace);
  preload(
    loadWorkspacePage,
    role === 'ADMIN' ? loadAdminScreen : role === 'LEADER' ? loadLeaderWorkspace : loadAssigneeWorkspace,
  );
}
