import type { ReactNode } from 'react';
import { AdminSectionLanding } from '../AdminSectionLanding.tsx';
import stickers from '../assets/shortcut-illustrations.webp';
import reportStickers from '../assets/report-stickers.webp';

const links = [
  {
    key: 'statistics',
    label: '질문 통계',
    description: '질문 의도와 답 없음 현황을 집계 데이터로 확인합니다.',
    image: stickers,
    crop: 'h-[237.04%] w-[300%] -left-[200%] -top-[123.61%]',
    frame: 'h-[25px] w-[30px]',
  },
  {
    key: 'question-logs',
    label: '답 없음 질문 처리',
    description: '답을 찾지 못한 질문을 확인하고 보완한 결과를 기록합니다.',
    image: stickers,
    crop: 'h-[237.04%] w-[300%] -left-[200%] -top-[123.61%]',
    frame: 'h-[25px] w-[30px]',
  },
  {
    key: 'knowledge',
    label: '지식 관리',
    description: '의도·예시 질문과 등록 Q&A를 관리하고 바로 반영합니다.',
    image: reportStickers,
    crop: 'h-[407.97%] w-[508.61%] -left-[306.62%] -top-[31.87%]',
    frame: 'h-5 w-[25px]',
  },
  {
    key: 'guidelines',
    label: '가이드라인 문서 목록',
    description: '업무 가이드라인의 문서 버전과 갱신 정보를 관리합니다.',
    image: reportStickers,
    crop: 'h-[407.97%] w-[508.61%] -left-[306.62%] -top-[31.87%]',
    frame: 'h-5 w-[25px]',
  },
];

export function AdminChatbotLayout({
  active,
  onNavigate,
  children,
}: {
  active: string;
  onNavigate: (menu: string) => void;
  children?: ReactNode;
}) {
  if (active === 'chatbot')
    return (
      <AdminSectionLanding
        title="챗봇 관리"
        description="질문 통계, 답 없음 질문 처리, 지식 관리, 가이드라인 문서 목록 관리"
        links={links}
        onNavigate={onNavigate}
      />
    );
  return (
    <div className="grid min-w-0 items-start gap-5 2xl:mx-6 xl:grid-cols-[270px_minmax(0,1fr)] xl:gap-9">
      <button
        type="button"
        onClick={() => onNavigate('chatbot')}
        className="w-fit min-h-11 border-0 bg-transparent px-1 text-sm text-(--ds-text) xl:hidden"
      >
        ‹ 챗봇 관리
      </button>
      <nav aria-label="챗봇 관리 메뉴" className="hidden gap-3 xl:grid">
        {links.map((item) => (
          <button
            key={item.key}
            type="button"
            onClick={() => onNavigate(item.key)}
            aria-current={active === item.key ? 'page' : undefined}
            className="flex min-h-13 min-w-0 items-center gap-3 rounded-xl max-sm:gap-2 max-sm:text-xs! border-0 bg-transparent px-3 text-left text-[15px] font-semibold text-(--ds-text) hover:bg-(--ds-workspaceSurface) aria-[current=page]:bg-(--ds-workspaceSurface) aria-[current=page]:shadow-sm"
          >
            <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface)">
              <span className={'relative block overflow-hidden ' + item.frame}>
                <img src={item.image} alt="" className={'absolute max-w-none ' + item.crop} />
              </span>
            </span>
            <span className="flex-1">{item.label}</span>
            {active === item.key && <span aria-hidden="true">›</span>}
          </button>
        ))}
      </nav>
      <div className="min-w-0">{children}</div>
    </div>
  );
}
