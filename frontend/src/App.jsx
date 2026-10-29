import { useState } from 'react';
import { Button, Card, Tag, Typography } from 'antd';

export default function App() {
  const [checked, setChecked] = useState(false);

  return (
    <main className="min-h-screen bg-slate-50 px-4 py-12 sm:px-8">
      <div className="mx-auto max-w-3xl">
        <header className="mb-8">
          <p className="mb-2 text-sm font-semibold text-blue-600">IT Lab AX · Team 4</p>
          <Typography.Title level={1}>교육 운영 업무관리 포털</Typography.Title>
          <Typography.Paragraph>
            프론트엔드 기본 환경을 확인하는 시작 화면입니다.
          </Typography.Paragraph>
        </header>
        <Card title="개발 환경 확인">
          <div className="flex flex-wrap gap-2">
            <Tag color="blue">React</Tag>
            <Tag color="cyan">Tailwind CSS</Tag>
            <Tag color="geekblue">Ant Design</Tag>
          </div>
          <p className="my-6 text-slate-600">
            버튼을 눌러 React 상태 변경과 Ant Design 컴포넌트 동작을 확인하세요.
          </p>
          <Button type="primary" onClick={() => setChecked((value) => !value)}>
            {checked ? '확인 초기화' : '동작 확인'}
          </Button>
          <p role="status" className="mt-4 text-slate-700">
            {checked ? '버튼 동작을 확인했습니다.' : '확인 대기 중입니다.'}
          </p>
        </Card>
      </div>
    </main>
  );
}
