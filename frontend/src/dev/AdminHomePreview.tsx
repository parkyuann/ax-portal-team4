import { reportRows, reportCounts, kstDate } from './complianceReport.ts';
import { Button, Card, Table } from 'antd';
import { FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { coursePreviewUrl } from './coursePreview.ts';
import { readPreviewCourses } from './coursePreviewStore.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';
import checklist from './admin-home-assets/checklist.svg';
import user from './admin-home-assets/user.svg';
import layers from './admin-home-assets/layers.svg';
import settings from './admin-home-assets/settings.svg';
import report from './admin-home-assets/report.svg';
import document from './admin-home-assets/document.svg';
import spreadsheet from './admin-home-assets/spreadsheet.svg';
import './admin-home-preview.css';

const requests = [
  { name: '예시 사용자 1', request: '가입 · 담당자 신청', date: '10.30. 09:30', scope: '조직 단위 1 · 영역 1', menu: 'approvals' },
  { name: '예시 사용자 2', request: '가입 · 담당자 신청', date: '10.30. 09:10', scope: '조직 단위 1 · 영역 2', menu: 'approvals' },
  { name: '예시 사용자 3', request: '가입 · 열람 전용 신청', date: '10.29. 17:40', scope: '조직 단위 1 · 영역 1', menu: 'approvals' },
  { name: '예시 사용자 4', request: '역할 미배정 · 부여 필요', date: '10.29. 16:20', scope: '조직 단위 1 · 가입 승인 완료', menu: 'users' },
];

const auditEvents = [
  { type: '일정 변경', title: '과정 일정 조정', date: '10.30. 09:32', description: '과정 1 · 일정 변경 기록' },
  { type: '권한 변경', title: '예시 사용자 역할 변경', date: '10.29. 16:20', description: '조직 단위 1 · 권한 변경 기록' },
  { type: '완료 취소', title: '예시 할 일 완료 취소', date: '10.29. 14:10', description: '과정 2 · 기존 이력 보존' },
];

const shortcuts = [
  { icon: checklist, title: '과정 · 담당자 배정', description: '과정 등록 · CSV 사전 검증', label: '과정 관리', menu: 'courses' },
  { icon: user, title: '사용자 · 권한', description: '가입 신청 검토 · 역할 부여', label: '권한 관리', menu: 'users' },
  { icon: layers, title: '할 일 템플릿', description: '기준일 · 반복 규칙 · 리더 확인', detail: '템플릿 편집 및 관리', label: '템플릿 관리', menu: 'templates' },
  { icon: settings, title: '환경 설정 · 마감 규칙', description: '공휴일 · 휴무일 · 영업일 당김', detail: '서비스 토큰과 설정 이력 관리', label: '환경 설정', menu: 'environment' },
  { icon: report, title: '이행 현황', description: '마감일 기준 완료 · 미완료 집계', detail: 'F33 권장 · 완료와 리더 확인 CSV', label: '이행 현황', menu: 'compliance' },
  { icon: document, title: '가이드라인 PDF', description: '문서 업로드 · 버전 관리', detail: '업무 지침과 근거 문서 관리', label: '문서 관리' },
];

const percent = (completed: number, total: number) => total ? Math.round(completed / total * 100) + '%' : '—';

export function AdminHomePreview({ businessId, onNavigate }: {
  businessId: string;
  onNavigate: (menu: string) => void;
}) {
  const { scenario, retry } = usePreviewLoadState('homeState');
  const courses = scenario === 'ready'
    ? readPreviewCourses(sessionStorage).filter(course => course.businessId === businessId)
    : [];
  const day = kstDate(new Date());
  const tasks = reportRows(courses, businessId);
  const active = courses.filter(course => course.status === 'ONGOING').map(course => { const counts = reportCounts(tasks.filter(task => task.courseId === course.id), day); return { ...course, completedTasks: counts.done, totalTasks: counts.total, overdueTasks: counts.overdue }; });
  const totals = active.reduce((sum, course) => ({ completed: sum.completed + course.completedTasks, total: sum.total + course.totalTasks }), { completed: 0, total: 0 });
  const pending = scenario === 'ready' && businessId === 'business-1' ? requests : [];
  const events = scenario === 'ready' && businessId === 'business-1' ? auditEvents : [];
  const approvals = pending.filter(item => item.menu === 'approvals').length;
  const missingRoles = pending.length - approvals;
  const unassigned = courses.filter(course => !course.assignments.some(group => group.userIds.length)).length;
  const activeUnassigned = active.filter(course => !course.assignments.some(group => group.userIds.length)).length;
  const ready = scenario === 'ready' || scenario === 'empty';
  const metrics = [
    { title: '가입 승인 대기', value: approvals, detail: '신청 검토', tone: 'accent' },
    { title: '역할 미배정', value: missingRoles, detail: '사용자', tone: 'accent' },
    { title: '담당자 미배정', value: unassigned, detail: '과정', tone: 'danger' },
    { title: '등록 과정', value: courses.length, detail: '운영 중 ' + active.length + '개' },
  ];
  const link = (label: string, menu?: string) => <Button className="admin-home-link" type="link" disabled={!menu} onClick={menu ? () => onNavigate(menu) : undefined}>{label}</Button>;

  return <div className="admin-home">
    {ready ? <section className="admin-home-metrics" aria-label="핵심 현황">
      {metrics.map(metric => <Card key={metric.title} className="admin-home-card">
        <p className="admin-home-muted">{metric.title}</p>
        <div className="admin-home-metric"><strong data-tone={metric.tone}>{metric.value}</strong><small>{metric.detail}</small></div>
      </Card>)}
    </section> : <Card className="admin-home-card"><FeedbackState state={scenario} title={scenario === 'error' ? '운영 현황을 불러오지 못했습니다.' : '운영 현황을 불러오는 중입니다.'} onRetry={retry} /></Card>}

    <section aria-labelledby="admin-shortcuts">
      <div className="admin-home-heading"><h2 id="admin-shortcuts">운영 관리 바로가기</h2><span>사업 / 조직 범위 안에서만 조회 · 변경 가능</span></div>
      <div className="admin-home-shortcuts">
        {shortcuts.map(({ icon, title, description, detail, label, menu }) => <Card key={title} className="admin-home-card admin-home-shortcut">
          <h3><span className="admin-home-icon"><img src={icon} alt="" /></span>{title}</h3>
          <p>{description}</p>
          <small>{detail ?? (ready ? (menu === 'courses' ? '담당자 미배정 ' + unassigned + '개' : '가입 ' + approvals + '건 · 역할 미배정 ' + missingRoles + '명') : '현황 조회 대기')}</small>
          {link(label + ' →', menu)}
        </Card>)}
      </div>
    </section>

    {ready && <>
      <div className="admin-home-columns">
        <Card className="admin-home-card">
          <div className="admin-home-heading"><h2>최근 가입 신청 · 검토할 요청</h2>{link('사용자 · 권한 관리 →', 'users')}</div>
          <div className="admin-home-tags"><span className="admin-home-badge is-accent">가입 승인 대기 {approvals}</span><span className="admin-home-badge">역할 미배정 {missingRoles}</span></div>
          <Table dataSource={pending} rowKey="name" size="small" pagination={false} scroll={{ x: 530 }}
            locale={{ emptyText: <FeedbackState state="empty" title="검토할 요청이 없습니다." /> }}
            columns={[
              { title: '신청자 / 대상', dataIndex: 'name', render: name => <strong>{name}</strong> },
              { title: '요청 내용', render: (_, row) => <>{row.request}<small>{row.scope}</small></> },
              { title: '접수 시각', dataIndex: 'date', width: 118 },
              { title: '검토', width: 90, render: (_, row) => link(row.menu === 'approvals' ? '검토 ›' : '설정 ›', row.menu) },
            ]} />
        </Card>
        <Card className="admin-home-card">
          <div className="admin-home-heading"><h2>최근 감사 이력</h2>{link('전체 보기 →', 'audit')}</div>
          {events.length === 0 ? <FeedbackState state="empty" title="최근 감사 이력이 없습니다." /> :
            <ul className="admin-home-audit">{events.map(event => <li key={event.title}>
              <div><span className="admin-home-badge">{event.type}</span><small>{event.date}</small></div>
              <strong>{event.title}</strong><small>{event.description}</small>
            </li>)}</ul>}
        </Card>
      </div>
      <Card className="admin-home-card">
        <div className="admin-home-heading"><h2>과정별 운영 이행 상태</h2>{link('과정 관리 전체 보기 →', 'courses')}</div>
        <div className="admin-home-course-summary">
          <strong>{businessId === 'business-1' ? '사업 1' : '사업 2'} · {active.length}개 과정</strong>
          <span>완료 {totals.completed} / {totals.total}건 · {percent(totals.completed, totals.total)}　|　미완료 {totals.total - totals.completed}건</span>
          <span className="admin-home-badge is-accent">미배정 {activeUnassigned}개</span>
        </div>
        <Table dataSource={active} rowKey="id" size="small" pagination={false} scroll={{ x: 620 }}
          locale={{ emptyText: <FeedbackState state="empty" title="운영 중인 과정이 없습니다." /> }}
          columns={[
            { title: '과정 / 조직', render: (_, course) => <><strong>{course.name}</strong><small>{course.orgUnitName}</small></> },
            { title: '완료 / 전체', width: 110, render: (_, course) => course.completedTasks + ' / ' + course.totalTasks },
            { title: '진행률', width: 84, render: (_, course) => percent(course.completedTasks, course.totalTasks) },
            { title: '기한 지남', width: 94, render: (_, course) => course.overdueTasks },
            { title: '담당자 배정', width: 168, render: (_, course) => course.assignments.some(group => group.userIds.length) ? <StatusTag tone="success">배정 완료</StatusTag> : <span className="admin-home-badge is-accent">미배정</span> },
            { title: '관리', width: 90, render: (_, course) => <Button className="admin-home-link" type="link" href={coursePreviewUrl(location.href, businessId, course.id).href}>상세 ›</Button> },
          ]} />
        <small className="admin-home-note">미배정은 담당자가 없는 과정을 집계합니다. 이행 수치는 과정 상세와 같은 업무 원본을 KST 오늘 기준으로 집계합니다.</small>
      </Card>
      <div className="admin-home-columns">
        <section className="admin-home-import" aria-label="CSV 사전 검증">
          <img src={spreadsheet} alt="" />
          <div><strong>CSV 일괄 가져오기 · 사전 검증</strong><small>추가 · 변경 · 오류를 Dry Run에서 확인한 뒤 최종 적용을 승인합니다.</small></div>
          <Button onClick={() => onNavigate('csv-import')}>CSV Dry Run</Button>
        </section>
        <Card className="admin-home-card admin-home-original"><strong>원본 과정 기능</strong><div>{link('이행 현황 리포트 →', 'compliance')} · {link('AI 질문 통계 →', 'statistics')}</div></Card>
      </div>
    </>}
  </div>;
}
