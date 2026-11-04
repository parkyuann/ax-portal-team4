import { useState } from 'react';
import { App, Button, Card } from 'antd';
import { FeedbackState } from '../shared/design-system/index.js';
import { WorkspaceLayout } from '../shared/layout/WorkspaceLayout.jsx';

const homeMenus = {
  assignee: [{ key: 'home', label: '담당자 홈' }, { key: 'tasks', label: '내 할 일' }, { key: 'completed', label: '완료한 할 일' }],
  leader: [{ key: 'home', label: '리더 홈' }, { key: 'review', label: '완료 확인' }, { key: 'members', label: '팀 구성원' }],
  admin: [{ key: 'home', label: '관리자 홈' }, { key: 'users', label: '가입 승인·사용자 권한' }, { key: 'courses', label: '과정 관리' }, { key: 'templates', label: '할 일 템플릿' }],
};
const sectionLabels = { home: '홈', tasks: '업무', organization: '조직', documents: '문서', settings: '설정' };
const otherMenus = {
  tasks: [{ key: 'tasks', label: '과정별 할 일' }],
  organization: [{ key: 'members', label: '구성원' }],
  documents: [{ key: 'documents', label: '문서 목록' }],
  settings: [{ key: 'preferences', label: '환경 설정' }],
};

// 개발 전용 화면: 사용자·권한이나 세션을 생성하지 않는다.
export default function WorkspacePreview() {
  const { message } = App.useApp();
  const [businessId, setBusinessId] = useState('business-1');
  const [roleId, setRoleId] = useState('assignee');
  const [section, setSection] = useState('home');
  const [menu, setMenu] = useState('home');
  const menus = section === 'home' ? homeMenus[roleId] : otherMenus[section];
  const title = menus.find(item => item.key === menu)?.label || sectionLabels[section];
  function changeSection(next) { setSection(next); setMenu((next === 'home' ? homeMenus[roleId] : otherMenus[next])[0].key); }
  return <WorkspaceLayout userName="예시 사용자" businesses={[{ value: 'business-1', label: '사업 1' }, { value: 'business-2', label: '사업 2' }]} businessId={businessId} onBusinessChange={next => { setBusinessId(next); setSection('home'); setMenu('home'); }} roles={[{ value: 'assignee', label: '담당자' }, { value: 'leader', label: '리더' }, { value: 'admin', label: '관리자' }]} roleId={roleId} onRoleChange={next => { setRoleId(next); setSection('home'); setMenu('home'); }} organizationName="조직 단위 1" activeSection={section} onSectionChange={changeSection} navigationTitle={roleId === 'admin' ? '시스템 관리' : roleId === 'leader' ? '조직 관리' : '나의 업무'} menuItems={menus} activeMenu={menu} onMenuChange={setMenu} scopeLines={[businessId === 'business-1' ? '사업 1 · 영역 1' : '사업 2 · 영역 1', roleId === 'assignee' ? '본인에게 배정된 업무' : '허용된 조직 · 영역']} title={title} description="목업으로 공통 레이아웃과 화면 전환을 확인하세요." breadcrumb={`${sectionLabels[section]} / ${title}`} footer={<span>공통 레이아웃 · 개발용 미리보기</span>} onGuide={() => message.info('이용 가이드는 준비 중입니다.')} onSupport={() => message.info('문의 채널은 운영 설정 후 연결합니다.')} actions={<Button href={`${import.meta.env.BASE_URL}design-system`}>공통 UI 확인</Button>}>
    <Card title="화면 본문"><FeedbackState state="empty" description={`${businessId === 'business-1' ? '사업 1' : '사업 2'} · ${title} 본문을 이 영역에 연결합니다.`} /><p className="ds-muted">사업·역할 선택과 메뉴 이동은 미리보기 상태에만 반영됩니다. 실제 인증·권한·캐시 연동은 후속 작업입니다.</p></Card>
  </WorkspaceLayout>;
}
