// 물어보기 관리 화면 공통 스타일. 리포트·감사 로그 표와 같은 토큰을 쓴다.
export const knowledgePanel =
  'min-w-0 overflow-hidden rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface)';
export const knowledgeTable =
  '[&_.ant-table]:bg-transparent! [&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead_th]:text-(--ds-secondary)! [&_.ant-table-thead_th]:text-xs [&_.ant-table-thead_th]:before:hidden [&_.ant-table-tbody_td]:text-[13px] [&_.ant-table-tbody_td]:text-(--ds-text)! [&_.ant-pagination]:justify-center [&_.ant-pagination]:px-4';
// 패널 안에서 표 테두리를 둥글게 감싼다(질문 통계 시안의 TOP 10 표).
export const framedTable =
  '[&_.ant-table-container]:overflow-hidden [&_.ant-table-container]:rounded-lg [&_.ant-table-container]:border [&_.ant-table-container]:border-solid [&_.ant-table-container]:border-(--ds-border) [&_.ant-pagination]:mb-0! [&_:is(th,td):first-child]:ps-6! [&_:is(th,td):last-child]:pe-6!';
export const knowledgeControls =
  '[&_.ant-btn]:rounded-md! [&_.ant-btn]:shadow-none! [&_.ant-input]:rounded-md! [&_.ant-select]:rounded-md!';

const kstFormatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
});

/** RFC3339 시각을 KST `YYYY-MM-DD HH:mm`으로 표시한다. */
export function formatKst(value: string) {
  const parts = Object.fromEntries(kstFormatter.formatToParts(new Date(value)).map((part) => [part.type, part.value]));
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour === '24' ? '00' : parts.hour}:${parts.minute}`;
}
