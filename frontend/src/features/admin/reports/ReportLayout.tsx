import type { ReactNode } from 'react';
import { AdminSectionLanding } from '../AdminSectionLanding.tsx';
import reportSticker from '../assets/report-stickers.webp';
import auditSticker from '../assets/shortcut-illustrations.webp';

export const reportCard =
  'min-w-0 rounded-xl! bg-(--ds-workspaceSurface)! shadow-none! [&_.ant-card-head]:border-b-0! [&_.ant-card-head]:min-h-12! [&_.ant-card-extra]:text-xs [&_.ant-card-extra]:text-(--ds-secondary)';
export const reportTable =
  '[&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead_th]:text-(--ds-secondary)! [&_.ant-table-thead_th]:text-xs [&_.ant-table-tbody_td]:text-[13px] [&_.ant-pagination]:justify-center';

export function ReportLayout({
  active,
  onNavigate,
  title,
  description,
  action,
  children,
}: {
  active: 'audit' | 'compliance' | 'reports';
  onNavigate?: (menu: string) => void;
  title?: string;
  description?: string;
  action?: ReactNode;
  children?: ReactNode;
}) {
  const links = [
    {
      key: 'compliance',
      label: '이행 현황 리포트',
      description: '기간과 조직·영역별 업무 진행 및 미완료 현황을 확인합니다.',
      image: reportSticker,
      crop: 'h-[382.09%] w-[520.68%] -left-[11.53%] -top-[257.09%]',
    },
    {
      key: 'audit',
      label: '감사 로그',
      description: '일정·권한·삭제와 완료 취소·승인 해제 이력을 확인합니다.',
      image: auditSticker,
      crop: 'h-[260.56%] w-[363.12%] -left-[138.53%] -top-[137.91%]',
    },
  ];
  if (active === 'reports' && onNavigate)
    return (
      <AdminSectionLanding
        title="리포트"
        description="이행 현황 리포트, 감사 로그 관리"
        links={links}
        onNavigate={onNavigate}
      />
    );
  return (
    <div
      className={`grid min-w-0 items-start gap-5 xl:grid-cols-[270px_minmax(0,1fr)] xl:gap-9 ${active === 'audit' ? '2xl:mx-6' : ''}`}
    >
      {onNavigate && (
        <button
          type="button"
          onClick={() => onNavigate('reports')}
          className="w-fit min-h-11 border-0 bg-transparent px-1 text-sm text-(--ds-text) xl:hidden"
        >
          ‹ 리포트
        </button>
      )}
      <nav aria-label="리포트 메뉴" className="hidden gap-2 xl:grid">
        {links.map((item) => (
          <button
            key={item.key}
            type="button"
            onClick={() => onNavigate?.(item.key)}
            disabled={!onNavigate}
            aria-current={item.key === active ? 'page' : undefined}
            className="flex min-h-13 min-w-0 items-center gap-3 rounded-xl max-sm:gap-2 max-sm:text-xs border-0 bg-transparent px-3 text-left font-semibold text-(--ds-text) hover:bg-(--ds-workspaceSurface) aria-[current=page]:bg-(--ds-workspaceSurface) aria-[current=page]:shadow-sm"
          >
            <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface)">
              <span className="relative block h-[23px] w-[25px] overflow-hidden">
                <img src={item.image} alt="" className={'absolute max-w-none ' + item.crop} />
              </span>
            </span>
            <span className="flex-1">{item.label}</span>
            {item.key === active && <span aria-hidden="true">›</span>}
          </button>
        ))}
      </nav>
      <section className="grid min-w-0 gap-5 [&_.ant-btn-primary]:rounded-md! [&_.ant-picker]:rounded-md! [&_.ant-select]:rounded-md! [&_.ant-input]:rounded-md!">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <header className={active === 'audit' ? 'min-h-[68px]' : undefined}>
            <h1 className="m-0 text-[28px] leading-10 font-bold">{title}</h1>
            <p className={`mb-0 mt-1 text-(--ds-secondary) ${active === 'audit' ? 'text-[13px]' : 'text-xs'}`}>
              {description}
            </p>
          </header>
          {action}
        </div>
        {children}
      </section>
    </div>
  );
}
