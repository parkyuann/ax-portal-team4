import type { ReactNode } from 'react';
import type { AuthContext, RoleAssignment } from '../auth/types.ts';
import { roleName } from '../auth/roleLabels.ts';
import { apiLeaderData } from '../leader/leaderData.ts';
import { StatusTag, useDesignSystem } from '../../shared/design-system/index.ts';
import infoIcon from './settings-info.svg';
import { userApi } from '../users/userApi.ts';
import { AsyncLoadState, useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';

const card =
  'grid min-w-0 grid-cols-1 gap-5 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-6 shadow-(--ds-guideShadow) max-[600px]:p-4';
const heading = 'm-0 text-2xl leading-9 font-extrabold';
const row = 'flex flex-wrap items-center justify-between gap-x-4 gap-y-2';
const action =
  'min-h-9 rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-3 text-[15px] leading-[1.5] font-semibold text-(--ds-text) shadow-(--ds-guideShadow) hover:bg-(--ds-subtle) focus-visible:outline-2 focus-visible:outline-(--ds-focus)';
const note = 'm-0 text-sm leading-[1.5] text-(--ds-muted)';
const modes = [
  { value: 'system', label: '시스템 설정' },
  { value: 'light', label: '라이트' },
  { value: 'dark', label: '다크' },
] as const;

function InfoNote({ children }: { children: ReactNode }) {
  return (
    <p className={`${note} flex items-start gap-1`}>
      <img className="shrink-0" src={infoIcon} alt="" />
      {children}
    </p>
  );
}

type ScopeRow = { id: string; organization: string; area: string; assignees: number };

async function loadLeaderScope(
  businessId: string,
  assignment: RoleAssignment,
  organizationId: string | undefined,
  signal: AbortSignal,
): Promise<ScopeRow[]> {
  const orgUnitId =
    assignment.scopeType === 'ORG_UNIT'
      ? (assignment.scopeId ?? undefined)
      : assignment.scopeType === 'AREA'
        ? organizationId
        : undefined;
  const areaId = assignment.scopeType === 'AREA' ? (assignment.scopeId ?? undefined) : undefined;
  const query = { status: 'ACTIVE' as const, orgUnitId, areaId, size: 100 };
  const [labels, firstPage] = await Promise.all([
    apiLeaderData(businessId).labels(signal),
    userApi.users({ ...query, page: 1 }, signal),
  ]);
  const users = [...firstPage.items];
  for (let page = 2; page <= firstPage.totalPages; page++) {
    users.push(...(await userApi.users({ ...query, page }, signal)).items);
  }
  const organizations = labels.organizations.filter((item) => !orgUnitId || item.id === orgUnitId);
  const areas = labels.areas.filter((item) => !areaId || item.id === areaId);
  const scope = new Map<string, ScopeRow>();
  if (orgUnitId) {
    const organization = organizations.find((item) => item.id === orgUnitId)?.name ?? '조직명 확인 필요';
    for (const area of areas) {
      const id = `${orgUnitId}:${area.id}`;
      scope.set(id, { id, organization, area: area.name, assignees: 0 });
    }
  }
  const organizationsById = new Map(organizations.map((item) => [item.id, item.name]));
  const areasById = new Map(areas.map((item) => [item.id, item.name]));
  for (const user of users) {
    const organization = user.orgUnitId && organizationsById.get(user.orgUnitId);
    if (!organization) continue;
    const assignee = user.roles.some(
      (role) => role.role === 'ASSIGNEE' && (role.businessId === businessId || role.businessId === null),
    );
    for (const id of new Set(user.areaIds)) {
      const area = areasById.get(id);
      if (!area) continue;
      const key = `${user.orgUnitId}:${id}`;
      const scopeRow = scope.get(key) ?? { id: key, organization, area, assignees: 0 };
      if (assignee) scopeRow.assignees++;
      scope.set(key, scopeRow);
    }
  }
  return [...scope.values()];
}

function LeaderScope({
  session,
  assignment,
  businessName,
}: {
  session?: AuthContext;
  assignment?: RoleAssignment;
  businessName: string;
}) {
  const businessId = session?.activeBusinessId;
  const organizationId = session?.application?.orgUnit?.id;
  const { data, ...state } = useAsyncLoad(
    async (signal) => {
      if (!session)
        return [
          { id: '1', organization: '조직 단위 1', area: '영역 1', assignees: 4 },
          { id: '2', organization: '조직 단위 1', area: '영역 2', assignees: 3 },
        ];
      return businessId && assignment ? loadLeaderScope(businessId, assignment, organizationId, signal) : [];
    },
    [businessId, assignment, organizationId, Boolean(session)],
  );

  return (
    <section className={card} aria-labelledby="settings-scope">
      <div className={row}>
        <h2 id="settings-scope" className={heading}>
          관리 범위
        </h2>
        <p className="m-0 text-[13px] text-(--ds-muted)">내가 조회하고 확인할 수 있는 범위예요</p>
      </div>
      <AsyncLoadState {...state} />
      {data && (
        <div
          className="min-w-0 overflow-x-auto rounded-xl border border-solid border-(--ds-border)"
          tabIndex={0}
          role="region"
          aria-label="관리 범위 표"
        >
          <table className="w-full min-w-[420px] max-sm:min-w-0 table-fixed border-collapse text-center text-[15px] leading-[1.5] max-sm:text-[13px]">
            <thead className="bg-(--ds-brandTintOnSurface) text-(--ds-secondary)">
              <tr>
                {['사업', '조직', '영역', '담당자'].map((label) => (
                  <th
                    key={label}
                    scope="col"
                    className="px-3 py-2 first:px-6 first:text-left max-sm:px-1.5 max-sm:first:px-3"
                  >
                    {label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="[&_td]:border-0 [&_td]:border-t [&_td]:border-solid [&_td]:border-(--ds-border) [&_td]:px-3 [&_td]:py-4 max-sm:[&_td]:px-1.5">
              {data.map((item) => (
                <tr key={item.id}>
                  <td className="px-6! text-left max-sm:px-3!">{businessName}</td>
                  <td>{item.organization}</td>
                  <td>{item.area}</td>
                  <td>{item.assignees}명</td>
                </tr>
              ))}
              {data.length === 0 && (
                <tr>
                  <td colSpan={4} className="text-(--ds-secondary)">
                    조회할 수 있는 관리 범위가 없습니다.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      )}
      <InfoNote>범위를 추가하거나 바꾸려면 관리자에게 요청해 주세요. 여기서는 바꿀 수 없어요.</InfoNote>
    </section>
  );
}

export function WorkspaceSettings({
  role,
  session,
  assignment,
  businessName,
  managementActions,
  onResetChat,
  onLogout,
}: {
  role: RoleAssignment['role'];
  session?: AuthContext;
  assignment?: RoleAssignment;
  businessName: string;
  managementActions?: ReactNode;
  onResetChat: () => void;
  onLogout?: () => void;
}) {
  const { mode, setMode } = useDesignSystem();
  const fields = [
    { label: '이름', value: session?.user.name ?? (role === 'LEADER' ? '예시 리더' : '예시 사용자') },
    { label: '이메일', value: session?.user.email ?? 'preview@example.com' },
    {
      label: '역할',
      value: (
        <span className="[&_.ds-status]:bg-(--ds-roleBadgeBg)! [&_.ds-status]:text-(--ds-roleBadge)!">
          <StatusTag tone="info">{roleName(role)}</StatusTag>
        </span>
      ),
    },
  ];
  return (
    <div className="mx-auto grid w-[78.22%] max-w-[1600px] grid-cols-1 gap-6 pt-12 pb-10 max-[1000px]:w-auto max-[1000px]:px-8 max-[1000px]:pt-8 max-sm:px-5 max-sm:pt-5 max-sm:gap-4">
      {role === 'ADMIN' && managementActions && (
        <section className="grid min-w-0 gap-5" aria-labelledby="settings-management">
          <header className="rounded-lg bg-(--ds-brandTintOnPage) px-4 py-6">
            <h1 id="settings-management" className="m-0 text-[28px] font-bold max-sm:text-2xl">
              설정
            </h1>
            <p className="mt-2 text-sm text-(--ds-secondary)">서비스 토큰 · 마감 규칙 관리</p>
          </header>
          {managementActions}
        </section>
      )}
      <section className={card} aria-labelledby="settings-profile">
        <h2 id="settings-profile" className={heading}>
          내 정보
        </h2>
        <dl className="m-0 flex min-w-0 flex-wrap gap-x-20 gap-y-4 max-[800px]:gap-x-8">
          {fields.map((field) => (
            <div key={field.label} className="grid min-w-0 gap-1">
              <dt className="text-[13px] leading-[1.5]">{field.label}</dt>
              <dd className="m-0 wrap-anywhere text-[15px] leading-[1.5] font-semibold">{field.value}</dd>
            </div>
          ))}
        </dl>
        <InfoNote>이름 · 이메일 · 역할은 관리자가 관리합니다. 바뀐 내용이 있으면 관리자에게 알려 주세요.</InfoNote>
      </section>
      {role === 'LEADER' && <LeaderScope session={session} assignment={assignment} businessName={businessName} />}
      <section className={card} aria-labelledby="settings-display">
        <h2 id="settings-display" className={heading}>
          화면 설정
        </h2>
        <div className={row}>
          <h3
            id="settings-theme"
            className="m-0 font-(family-name:--ds-font-body)! text-lg leading-[1.5] font-semibold"
          >
            색상 모드
          </h3>
          <div
            role="group"
            aria-labelledby="settings-theme"
            className="flex min-h-11 flex-wrap items-center gap-3 rounded-lg bg-(--ds-subtle) px-3 py-1 max-[480px]:gap-0 max-[480px]:px-1"
          >
            {modes.map((item) => (
              <button
                key={item.value}
                type="button"
                aria-pressed={mode === item.value}
                onClick={() => setMode(item.value)}
                className="min-h-9 rounded-md border border-solid border-transparent bg-transparent px-3 text-[15px] font-medium text-(--ds-secondary) aria-pressed:border-(--ds-border) aria-pressed:bg-(--ds-workspaceSurface) aria-pressed:font-semibold aria-pressed:text-(--ds-text) aria-pressed:shadow-(--ds-guideShadow) focus-visible:outline-2 focus-visible:outline-(--ds-focus)"
              >
                {item.label}
              </button>
            ))}
          </div>
        </div>
        <div className={`${row} border-0 border-t border-solid border-(--ds-border) pt-5`}>
          <div>
            <h3 className="m-0 font-(family-name:--ds-font-body)! text-lg leading-[1.5] font-semibold">
              챗봇 버튼 위치
            </h3>
            <p className={note}>옮겨 둔 챗봇 버튼을 화면 오른쪽 아래로 되돌립니다.</p>
          </div>
          <button type="button" className={action} onClick={onResetChat}>
            원래 위치로
          </button>
        </div>
      </section>
      <section className={`${card} flex! ${row}`} aria-labelledby="settings-login">
        <div>
          <h2 id="settings-login" className={heading}>
            로그인
          </h2>
          <p className={note}>
            마지막 사용 후 4시간, 로그인 후 최대 12시간이 지나면 안전을 위해 자동으로 로그아웃됩니다.
          </p>
        </div>
        <button type="button" className={action} onClick={onLogout} disabled={!onLogout}>
          로그아웃
        </button>
      </section>
    </div>
  );
}
