import { Suspense, type ReactNode } from 'react';
import type { AuthContext } from '../auth/types.ts';
import type { LeaderDataSource } from '../leader/leaderData.ts';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { AdminHome } from './home/AdminHome.tsx';
import { ReportLayout } from './reports/ReportLayout.tsx';
import { AdminChatbotLayout } from './chatbot/AdminChatbotLayout.tsx';
import { lazyNamed, ScreenLoading } from '../../shared/lazy/lazyScreen.tsx';
// 관리자 메뉴 화면은 처음 열 때 받는다. 관리자 홈·보고서·챗봇 틀만 바로 포함한다.
const AdminTaskReviews = lazyNamed(() => import('./tasks/AdminTaskReviews.tsx'), 'AdminTaskReviews');
const AdminKnowledge = lazyNamed(() => import('../knowledge/AdminKnowledge.tsx'), 'AdminKnowledge');
const AdminQuestionLogs = lazyNamed(() => import('../knowledge/AdminQuestionLogs.tsx'), 'AdminQuestionLogs');
const QuestionStatistics = lazyNamed(() => import('../knowledge/QuestionStatistics.tsx'), 'QuestionStatistics');
const AdminUsers = lazyNamed(() => import('./users/AdminUsers.tsx'), 'AdminUsers');
const AdminCourses = lazyNamed(() => import('./courses/AdminCourses.tsx'), 'AdminCourses');
const AdminCourseCsv = lazyNamed(() => import('./courses/AdminCourseCsv.tsx'), 'AdminCourseCsv');
const AdminTemplates = lazyNamed(() => import('./templates/AdminTemplates.tsx'), 'AdminTemplates');
const AdminDocuments = lazyNamed(() => import('./documents/AdminDocuments.tsx'), 'AdminDocuments');
const AdminEnvironment = lazyNamed(() => import('./settings/AdminEnvironment.tsx'), 'AdminEnvironment');
const AuditLogs = lazyNamed(() => import('./reports/AuditLogs.tsx'), 'AuditLogs');
const ComplianceReport = lazyNamed(() => import('./reports/ComplianceReport.tsx'), 'ComplianceReport');

// 이행 현황은 서버 API가 없어 과정 등록 예시 저장소의 사업 1 데이터를 표시한다.
const complianceBusinessId = 'business-1';
const noBusiness = <FeedbackState state="empty" title="선택된 사업이 없습니다." />;

export function AdminScreen({
  menu,
  session,
  leaderSource,
  initialReviewCourseId,
  onNavigate,
  onBusinessChange,
  onResetChat,
  onLogout,
}: {
  menu: string;
  session: AuthContext;
  leaderSource: LeaderDataSource;
  initialReviewCourseId: string;
  onNavigate: (menu: string) => void;
  onBusinessChange?: (id: string) => void;
  onResetChat: () => void;
  onLogout?: () => void;
}) {
  const businessId = session.activeBusinessId;
  const businesses = session.availableBusinesses ?? [];
  const businessName = businesses.find((business) => business.id === businessId)?.name;
  const chatbot = (content: ReactNode) => (
    <AdminChatbotLayout active={menu} onNavigate={onNavigate}>
      <Suspense fallback={<ScreenLoading />}>{businessId ? content : noBusiness}</Suspense>
    </AdminChatbotLayout>
  );

  switch (menu) {
    case 'home':
      return (
        <AdminHome
          key={businessId}
          auditBusinessId={businessId ?? undefined}
          userName={session.user.name}
          onNavigate={onNavigate}
        />
      );
    case 'reports':
      return <ReportLayout active="reports" onNavigate={onNavigate} />;
    case 'chatbot':
      return <AdminChatbotLayout active="chatbot" onNavigate={onNavigate} />;
    case 'compliance':
      return <ComplianceReport key={complianceBusinessId} businessId={complianceBusinessId} onNavigate={onNavigate} />;
    case 'environment':
      return <AdminEnvironment key={businessId} session={session} onResetChat={onResetChat} onLogout={onLogout} />;
    case 'guidelines':
      return (
        <AdminDocuments
          key={businessId}
          source={leaderSource}
          businessId={businessId ?? undefined}
          onNavigate={onNavigate}
        />
      );
    case 'knowledge':
      return chatbot(businessId && <AdminKnowledge key={businessId} businessId={businessId} onNavigate={onNavigate} />);
    case 'question-logs':
      return chatbot(
        businessId && <AdminQuestionLogs key={businessId} businessId={businessId} onNavigate={onNavigate} />,
      );
    case 'statistics':
      return chatbot(businessId && <QuestionStatistics key={businessId} businessId={businessId} />);
  }
  if (!businessId) return noBusiness;
  switch (menu) {
    case 'task-review':
      return (
        <AdminTaskReviews
          key={businessId}
          businessId={businessId}
          source={leaderSource}
          initialCourseId={initialReviewCourseId}
        />
      );
    case 'audit':
      return (
        <AuditLogs key={businessId} businessId={businessId} businessName={businessName ?? ''} onNavigate={onNavigate} />
      );
    case 'csv-import':
      return <AdminCourseCsv key={businessId} businessId={businessId} onBack={() => onNavigate('courses')} />;
    case 'courses':
      return <AdminCourses key={businessId} businessId={businessId} onImport={() => onNavigate('csv-import')} />;
    case 'users':
    case 'approvals':
      return (
        <AdminUsers
          key={businessId + menu}
          businessId={businessId}
          businessName={businessName ?? '—'}
          approvals={menu === 'approvals'}
          onNavigate={onNavigate}
        />
      );
    case 'templates':
      return (
        <AdminTemplates
          key={businessId}
          businessId={businessId}
          businesses={businesses.map((business) => ({ value: business.id, label: business.name }))}
          onBusinessChange={onBusinessChange}
        />
      );
    default:
      return noBusiness;
  }
}
