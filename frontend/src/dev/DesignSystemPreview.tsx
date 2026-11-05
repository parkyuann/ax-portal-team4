import { useState } from 'react';
import { Alert, App, Button, Card, Checkbox, Form, Input, Radio, Select, Space, Tabs, Typography } from 'antd';
import { AppIcon, ConfirmDialog, FeedbackState, PageLayout, StatusTag, foundations, iconNames, palettes, useDesignSystem } from '../shared/design-system/index.ts';
import './design-system-preview.css';

function Foundations() {
  const { resolvedMode } = useDesignSystem();
  return <div className="preview-grid">
    <Card title="의미별 색상"><div className="swatch-grid">{(['page', 'surface', 'subtle', 'text', 'secondary', 'border', 'primary', 'info', 'success', 'warning', 'danger'] as const).map((name) => <div className="swatch" key={name}><div style={{ backgroundColor: palettes[resolvedMode][name] }} /><strong>{name}</strong><code>{palettes[resolvedMode][name]}</code></div>)}</div></Card>
    <Card title="타이포그래피"><div className="ds-stack">{Object.entries(foundations.typography).map(([name, type]) => <div key={name} className={`type-sample type-${name}`} style={{ fontSize: type.size, lineHeight: `${type.lineHeight}px`, fontWeight: type.weight }}><small>{name} · {type.size}/{type.lineHeight}</small>업무의 새로운 연결</div>)}</div></Card>
    <Card title="간격·모서리"><div className="ds-stack"><div className="ds-row">{Object.values(foundations.space).map((value) => <div className="space-sample" key={value}><div style={{ width: value }} /><span>{value}px</span></div>)}</div><div className="ds-row">{Object.entries(foundations.radius).map(([name, value]) => <div className="radius-sample" key={name} style={{ borderRadius: value }}>{name}<br />{value}px</div>)}</div></div></Card>
  </div>;
}

function Controls() {
  const { message } = App.useApp();
  return <div className="preview-grid">
    <Card title="버튼"><div className="ds-stack"><div className="ds-row"><Button type="primary" onClick={() => message.success('기본 동작을 확인했습니다.')}>주요 액션</Button><Button>보조 액션</Button><Button type="link">텍스트 액션</Button></div><div className="ds-row"><Button type="primary" disabled>비활성</Button><Button loading>불러오는 중</Button><Button type="primary" danger>위험 액션</Button></div><div className="ds-row"><Button size="small">작게</Button><Button>기본</Button><Button size="large">크게</Button></div></div></Card>
    <Card title="입력·선택"><Form layout="vertical" requiredMark={false} onFinish={() => message.success('입력값 검증이 완료되었습니다.')}><Form.Item name="name" label="이름" rules={[{ required: true, whitespace: true, message: '이름을 입력해 주세요.' }]}><Input placeholder="이름을 입력해 주세요" allowClear /></Form.Item><Form.Item label="밑줄 입력" htmlFor="demo-email"><Input id="demo-email" variant="underlined" placeholder="이메일을 입력하세요" allowClear /></Form.Item><Form.Item label="조직 단위" htmlFor="demo-org"><Select id="demo-org" placeholder="조직을 선택하세요" options={[{ value: 'org-1', label: '조직 단위 1' }, { value: 'org-2', label: '조직 단위 2' }]} /></Form.Item><Button htmlType="submit">입력 검증 확인</Button></Form></Card>
    <Card title="상태·기본 컨트롤"><div className="ds-stack"><div className="ds-row"><StatusTag tone="info">승인 대기</StatusTag><StatusTag tone="success">완료</StatusTag><StatusTag tone="warning">마감 임박</StatusTag><StatusTag tone="danger">기한 지남</StatusTag></div><Checkbox>선택 항목</Checkbox><Radio.Group defaultValue="one"><Radio value="one">항목 1</Radio><Radio value="two">항목 2</Radio></Radio.Group><Input disabled value="수정할 수 없는 항목" /></div></Card>
  </div>;
}

function Feedback() {
  const [state, setState] = useState<'loading' | 'empty' | 'error'>('loading');
  return <div className="preview-grid"><Card title="피드백 상태"><Space orientation="vertical" size="middle" style={{ width: '100%' }}><Radio.Group value={state} onChange={(event) => setState(event.target.value)} optionType="button" options={[{ label: '로딩', value: 'loading' }, { label: '빈 상태', value: 'empty' }, { label: '오류', value: 'error' }]} /><FeedbackState state={state} description="네트워크 상태를 확인하고 다시 시도해 주세요." onRetry={() => setState('loading')} /></Space></Card><Card title="안내 메시지"><div className="ds-stack"><Alert type="info" showIcon title="진행 상태를 확인하고 있어요." /><Alert type="success" showIcon title="처리가 완료되었습니다." /><Alert type="warning" showIcon title="입력 내용을 확인해 주세요." /><Alert type="error" showIcon title="요청을 처리하지 못했습니다." /></div></Card></div>;
}

function Dialogs() {
  const [open, setOpen] = useState(false);
  const [fail, setFail] = useState(false);
  const [done, setDone] = useState(false);
  return <Card title="비동기 확인 모달"><div className="ds-stack"><Typography.Paragraph>확인 중 중복 클릭과 닫기를 막고, 실패하면 같은 모달 안에서 다시 시도합니다.</Typography.Paragraph><Checkbox checked={fail} onChange={(event) => setFail(event.target.checked)}>실패 상황 시연</Checkbox><div><Button type="primary" onClick={() => setOpen(true)}>확인 모달 열기</Button></div><p role="status">{done ? '확인 처리가 완료되었습니다.' : '확인 대기 중입니다.'}</p></div><ConfirmDialog open={open} title="변경 내용을 적용할까요?" onCancel={() => setOpen(false)} onConfirm={async () => { await new Promise((resolve) => setTimeout(resolve, 500)); if (fail) throw new Error('예시 오류'); setDone(true); setOpen(false); }}>적용 전에 입력 내용을 다시 확인해 주세요.</ConfirmDialog></Card>;
}

export default function DesignSystemPreview() {
  const { mode, setMode } = useDesignSystem();
  const items = [
    { key: 'foundations', label: '기반 토큰', children: <Foundations /> },
    { key: 'controls', label: '입력·상태', children: <Controls /> },
    { key: 'feedback', label: '피드백', children: <Feedback /> },
    { key: 'dialogs', label: '확인 모달', children: <Dialogs /> },
    { key: 'icons', label: '아이콘', children: <Card title="Figma 원본 아이콘"><div className="ds-row">{iconNames.map((name) => <span key={name} className="icon-sample"><AppIcon name={name} /><span>{name}</span></span>)}</div></Card> },
  ];
  return <PageLayout title="LION TIME · 디자인 시스템" description="개발 전용 · 공통 토큰과 UI 상태 확인" actions={<Select aria-label="색상 모드" value={mode} onChange={setMode} options={[{ label: '시스템 설정', value: 'system' }, { label: '라이트', value: 'light' }, { label: '다크', value: 'dark' }]} />}><Tabs defaultActiveKey="controls" items={items} /></PageLayout>;
}
