import './fonts/fonts.css';
import { Alert } from 'antd';
import type { LeaderDataSource } from './leaderData.ts';
import { LeaderDocuments } from './LeaderDocuments.tsx';
import { LeaderHome } from './LeaderHome.tsx';
import { LeaderReviews } from './LeaderReviewViews.tsx';
import { LeaderMembers } from './LeaderMemberViews.tsx';
import { LabelContext } from './leaderView.tsx';
import { useAsyncLoad } from '../../shared/hooks/useAsyncLoad.tsx';
export { LeaderAvatar } from './leaderView.tsx';

// Authenticated workspace and development preview use the exact same view components.
// Only their explicitly selected data source differs.
export function LeaderWorkspace({
  source,
  view,
  userName,
  scope,
  onNavigate,
}: {
  source: LeaderDataSource;
  view: string;
  userName: string;
  scope: string;
  onNavigate: (view: string) => void;
}) {
  const labels = useAsyncLoad((signal) => source.labels(signal), [source]);
  return (
    <LabelContext.Provider value={labels.data ?? { organizations: [], areas: [] }}>
      <div
        className={`leader-workspace [--ds-font-body:LeaderPretendard] [--ds-font-heading:LeaderSuite] font-(family-name:--ds-font-body) text-(--ds-text) [&_p]:m-0 [&_h2]:m-0 [&_h2]:font-(family-name:--ds-font-heading)`}
      >
        {labels.error && (
          <Alert
            className="mx-14 mt-4"
            type="warning"
            title="조직·영역 이름을 불러오지 못했습니다."
            action={<button onClick={labels.retry}>재시도</button>}
          />
        )}
        {source.mode === 'mock' && (
          <span className="sr-only" role="note">
            예시 데이터 · 서버에 저장되지 않습니다.
          </span>
        )}
        {view === 'home' ? (
          <LeaderHome source={source} userName={userName} scope={scope} onNavigate={onNavigate} />
        ) : view === 'documents' ? (
          <LeaderDocuments source={source} />
        ) : view === 'review' ? (
          <LeaderReviews source={source} scope={scope} />
        ) : (
          <LeaderMembers source={source} pending={view === 'leader-approvals'} onNavigate={onNavigate} />
        )}
      </div>
    </LabelContext.Provider>
  );
}
