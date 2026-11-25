import { useEffect, useState } from 'react';
import { Button, Card, Table } from 'antd';
import { leaderApi } from '../features/leader/leaderApi.ts';
import type { UserDto } from '../features/leader/leaderApi.ts';
import { listAuditLogs } from './auditApi.ts';
import type { AuditLog } from './auditApi.ts';
import { auditLabels } from './auditLogs.ts';
import { FeedbackState } from '../shared/design-system/index.ts';

import shortcutIllustrations from './admin-home-assets/shortcut-illustrations.png';
import lionFace from '../shared/layout/assets/lion-face.png';

const card = "bg-(--ds-workspaceSurface)! shadow-none! [&_.ant-card-head]:border-b-0";

const shortcuts = [
  { crop: "h-[34px] w-[39px]", image: "h-[257.93%] left-[-12.66%] top-[-14.11%] w-[335.37%]", title: '사용자 · 권한', description: '가입 신청 검토 · 역할 부여', menu: 'users' },
  { crop: "h-[34px] w-[36px]", image: "h-[278.26%] left-[-151.03%] top-[-23.1%] w-[395.88%]", title: '과정 · 담당자 배정', description: '과정 등록 · CSV 사전 검증', menu: 'courses' },
  { crop: "h-8 w-[36px]", image: "h-[274.53%] left-[-257.14%] top-[-20.11%] w-[365.71%]", title: '템플릿 편집 · 관리', description: '기준일 · 반복 규칙 · 리더 확인', menu: 'templates' },
  { crop: "h-8 w-[36px]", image: "h-[250.37%] left-[-14.35%] top-[-133.74%] w-[339.07%]", title: '설정', description: '서비스 토큰 · 마감 규칙 관리', menu: 'environment' },
  { crop: "h-[34px] w-[36px]", image: "h-[256%] left-[-142.93%] top-[-134.25%] w-[368.35%]", title: '시스템 리포트 · 감사 로그', description: '이행 현황 리포트 · 업무 취소 이력', menu: 'compliance' },
  { crop: "h-[29.934px] w-[36px]", image: "h-[269.47%] left-[-233.48%] top-[-145.26%] w-[336.11%]", title: '챗봇 관리', description: '가이드라인 문서 · AI 질문 통계', menu: 'statistics' },
];

export function AdminHomePreview({ live, userName, onNavigate, auditBusinessId }: {
  live: boolean;
  auditBusinessId?: string;
  userName: string;
  onNavigate: (menu: string) => void;
}) {
  const [audit, setAudit] = useState<AuditLog[]>();
  const [auditError, setAuditError] = useState(false);
  const [auditRevision, reloadAudit] = useState(0);
  const [pending, setPending] = useState<{ rows: UserDto[]; total: number }>();
  const [error, setError] = useState(false);
  const [revision, reload] = useState(0);
  useEffect(() => {
    if (!live) return;
    const controller = new AbortController();
    setError(false);
    leaderApi.users({ status: 'PENDING', page: 1, size: 3 }, controller.signal)
      .then(result => { if (!controller.signal.aborted) setPending({ rows: result.items, total: result.totalElements }); })
      .catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [live, revision]);

  useEffect(() => {
    if (!auditBusinessId) return;
    const controller = new AbortController();
    setAuditError(false);
    void listAuditLogs({ businessId: auditBusinessId, page: 1, size: 3 }, controller.signal)
      .then(result => { if (!controller.signal.aborted) setAudit(result.items); })
      .catch(() => { if (!controller.signal.aborted) setAuditError(true); });
    return () => controller.abort();
  }, [auditBusinessId, auditRevision]);

  return <div className="grid items-start gap-5 xl:grid-cols-[minmax(220px,1fr)_minmax(0,4fr)]">
    <Card className={card + " overflow-hidden [&_.ant-card-body]:p-0!"}>
      <div className="h-20 bg-(--ds-brand)" />
      <div className="grid justify-items-center gap-3 p-5">
        <span className="relative -mt-20 size-[104px] overflow-hidden rounded-full bg-(--ds-workspace)"><img src={lionFace} alt="" className="absolute inset-[14%] size-[72%] object-contain" /></span>
        <strong>{userName}</strong>
        <span className="text-xs text-(--ds-secondary)">관리자</span>
        <Button onClick={() => onNavigate('courses')}>담당 과정 ›</Button>
      </div>
    </Card>
    <div className="grid min-w-0 gap-5">
      <Card title="운영 관리 바로가기" className={card}>
        <div className="grid gap-3 lg:grid-cols-2 2xl:grid-cols-3">
          {shortcuts.map(item => <button type="button" key={item.menu} onClick={() => onNavigate(item.menu)}
            className="flex items-center gap-3 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-4 py-3 text-left text-(--ds-text) shadow-sm hover:border-(--ds-brand) focus-visible:outline-2 focus-visible:outline-(--ds-focus)">
            <span className="grid size-14 shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface)"><span className={"relative block overflow-hidden " + item.crop}><img src={shortcutIllustrations} alt="" className={"absolute max-w-none " + item.image} /></span></span>
            <span className="min-w-0 flex-1"><strong>{item.title}</strong><span className="mt-1 block text-xs">{item.description}</span></span>
            <span aria-hidden="true">›</span>
          </button>)}
        </div>
      </Card>
      <div className="grid min-w-0 items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.8fr)]">
        <Card title="최근 감사 이력" className={card} extra={<Button type="link" onClick={() => onNavigate('audit')}>전체 보기</Button>}>
          {auditError ? <FeedbackState state="error" onRetry={() => reloadAudit(value => value + 1)} />
            : auditBusinessId && !audit ? <FeedbackState state="loading" />
            : audit?.length ? <ul className="m-0 grid list-none gap-3 p-0">{audit.map(row => <li key={row.id} className="grid gap-1 border-0 border-b border-solid border-(--ds-border) pb-3">
              <strong>{auditLabels[row.action] ?? row.action}</strong>
              <span className="text-xs text-(--ds-secondary)">{row.targetType} · {row.targetId}</span>
              <time className="text-xs text-(--ds-secondary)" dateTime={row.createdAt}>{new Date(row.createdAt).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' })}</time>
            </li>)}</ul> : <FeedbackState state="empty" title="표시할 감사 이력이 없습니다." />}
        </Card>
        <Card title="가입 신청 · 요청 검토" className={card} extra={<Button type="link" onClick={() => onNavigate('users')}>사용자 · 권한 관리</Button>}>
          {error ? <FeedbackState state="error" onRetry={() => reload(value => value + 1)} /> : <>
            {pending && <p className="mb-3 text-sm font-semibold">가입 승인 대기 {pending.total}건</p>}
            <Table size="small" rowKey="id" loading={live && !pending} pagination={false} dataSource={pending?.rows ?? []}
              locale={{ emptyText: '표시할 가입 신청이 없습니다.' }} columns={[
                { title: '신청자 / 대상', render: (_, row) => <><strong>{row.name}</strong><div className="text-xs text-(--ds-secondary)">{row.email}</div></> },
                { title: '검토', render: () => <Button type="link" onClick={() => onNavigate('approvals')}>확인 ›</Button> },
              ]} />
          </>}
        </Card>
      </div>
    </div>
  </div>;
}
