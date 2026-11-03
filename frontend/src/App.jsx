import { lazy, Suspense, useState } from 'react';
import { Button, Card, Tag, Typography } from 'antd';
import { FeedbackState, PageLayout, StatusTag } from './shared/design-system/index.js';

const DesignSystemPreview = import.meta.env.DEV ? lazy(() => import('./dev/DesignSystemPreview.jsx')) : null;

export default function App() {
  const [checked, setChecked] = useState(false);

  if (DesignSystemPreview && location.pathname.replace(/\/$/, '').endsWith('/design-system')) {
    return <Suspense fallback={<FeedbackState state="loading" />}><DesignSystemPreview /></Suspense>;
  }

  return (
    <PageLayout title="교육 운영 업무관리 포털" description="프론트엔드 기본 환경을 확인하는 시작 화면입니다." actions={import.meta.env.DEV && <a href={`${import.meta.env.BASE_URL}design-system`}>공통 UI 확인</a>}>
        <Card title="개발 환경 확인">
          <div className="flex flex-wrap gap-2">
            <Tag color="blue">React</Tag>
            <Tag color="cyan">Tailwind CSS</Tag>
            <Tag color="geekblue">Ant Design</Tag>
          </div>
          <Typography.Paragraph className="starter-description ds-muted">
            버튼을 눌러 React 상태 변경과 Ant Design 컴포넌트 동작을 확인하세요.
          </Typography.Paragraph>
          <Button type="primary" onClick={() => setChecked((value) => !value)}>
            {checked ? '확인 초기화' : '동작 확인'}
          </Button>
          <p role="status" className="starter-status">
            <StatusTag tone={checked ? 'success' : 'info'}>{checked ? '버튼 동작을 확인했습니다.' : '확인 대기 중입니다.'}</StatusTag>
          </p>
        </Card>
    </PageLayout>
  );
}
