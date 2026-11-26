import type { ReactNode } from 'react';
import type { AuthContext } from '../auth/types.ts';
import type { LeaderDataSource } from '../leader/leaderData.ts';
import { AdminTaskReviews } from './tasks/AdminTaskReviews.tsx';
import { AdminKnowledge } from '../knowledge/AdminKnowledge.tsx';
import { AdminQuestionLogs } from '../knowledge/AdminQuestionLogs.tsx';
import { QuestionStatistics } from '../knowledge/QuestionStatistics.tsx';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { AdminHome } from './home/AdminHome.tsx';
import { AdminUsers } from './users/AdminUsers.tsx';
import { AdminCourses } from './courses/AdminCourses.tsx';
import { AdminCourseCsv } from './courses/AdminCourseCsv.tsx';
import { AdminTemplates } from './templates/AdminTemplates.tsx';
import { AdminDocuments } from './documents/AdminDocuments.tsx';
import { AdminEnvironment } from './settings/AdminEnvironment.tsx';
import { AuditLogs } from './reports/AuditLogs.tsx';
import { ComplianceReport } from './reports/ComplianceReport.tsx';
import { ReportLayout } from './reports/ReportLayout.tsx';
import { AdminChatbotLayout } from './chatbot/AdminChatbotLayout.tsx';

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
      {businessId ? content : noBusiness}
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
