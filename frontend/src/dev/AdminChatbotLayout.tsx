import type { ReactNode } from 'react';
import stickers from './admin-home-assets/shortcut-illustrations.png';
import reportStickers from './admin-home-assets/report-stickers.png';

const links = [
  { key: 'statistics', label: '질문 통계', image: stickers, crop: 'h-[237.04%] w-[300%] -left-[200%] -top-[123.61%]', frame: 'h-[25px] w-[30px]' },
  { key: 'guidelines', label: '가이드라인 문서 목록', image: reportStickers, crop: 'h-[407.97%] w-[508.61%] -left-[306.62%] -top-[31.87%]', frame: 'h-5 w-[25px]' },
];

export function AdminChatbotLayout({ active, onNavigate, children }: {
  active: string; onNavigate: (menu: string) => void; children: ReactNode;
}) {
  return <div className="grid min-w-0 items-start gap-5 2xl:mx-6 xl:grid-cols-[270px_minmax(0,1fr)] xl:gap-9">
    <nav aria-label="챗봇 관리 메뉴" className="flex flex-wrap gap-3 xl:grid">
      {links.map(item => <button key={item.key} type="button" onClick={() => onNavigate(item.key)}
        aria-current={active === item.key ? 'page' : undefined}
        className="flex min-h-13 items-center gap-3 rounded-xl border-0 bg-transparent px-3 text-left text-[15px] font-semibold text-(--ds-text) hover:bg-(--ds-workspaceSurface) aria-[current=page]:bg-(--ds-workspaceSurface) aria-[current=page]:shadow-sm">
        <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface)">
          <span className={'relative block overflow-hidden ' + item.frame}><img src={item.image} alt="" className={'absolute max-w-none ' + item.crop} /></span>
        </span>
        <span className="flex-1">{item.label}</span>
        {active === item.key && <span aria-hidden="true">›</span>}
      </button>)}
    </nav>
    <div className="min-w-0">{children}</div>
  </div>;
}
