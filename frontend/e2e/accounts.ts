// seed/dev-seed.sql의 데모 계정. 데모 로그인은 이메일+이름으로 한다.
export const accounts = {
  admin: { email: 'admin01@example.com', name: '여도담' },
  leader: { email: 'lead01@example.com', name: '엄하늘' },
  assignee: { email: 'user01@example.com', name: '강가온' },
  viewer: { email: 'viewer01@example.com', name: '손지안' },
  otherLeader: { email: 'lead02@example.com', name: '안새봄' },
} as const;

export type Role = keyof typeof accounts;

export const roles = Object.keys(accounts) as Role[];

// global-setup이 저장하는 역할별 로그인 상태 파일 (저장소에 올리지 않는다).
export const authFile = (role: Role) => `e2e/.auth/${role}.json`;
