export const leaderUi = {
  card: 'ds-workspace-surface min-w-0 rounded-xl p-6 shadow-(--ds-shadow) [&_p]:m-0 [&_h2]:m-0 [&_h2]:font-(family-name:--ds-font-heading) [&_h2]:text-lg [&_h2]:font-extrabold',
  table:
    '[[data-theme=dark]_&_th]:text-(--ds-text) w-full min-w-[650px] max-xl:min-w-[520px] table-fixed border-collapse text-left text-xs [&_th]:h-10 [&_th]:px-6 [&_th]:py-2 [&_th]:font-bold [&_th]:text-(--ds-secondary) [&_td]:px-6 [&_td]:py-3 max-xl:[&_th]:px-3 max-xl:[&_td]:px-3 [&_thead]:bg-(--ds-brandTintOnSurface) [&_tbody_tr]:border-0 [&_tbody_tr]:border-b [&_tbody_tr]:border-solid [&_tbody_tr]:border-(--ds-border) [&_tbody_tr:last-child]:border-b-0',
  pagination:
    '[&_.ant-pagination-item]:min-w-5! [&_.ant-pagination-item]:border-0! [&_.ant-pagination-item]:bg-transparent! [&_.ant-pagination-item-active]:font-bold! [&_.ant-pagination-item-link]:border-0! [&_.ant-pagination-item-link]:bg-transparent!',
  back: 'flex size-6 items-center justify-center border-0 bg-transparent p-0',
  modal:
    '[[data-theme=dark]_&_.ant-modal-container]:border [[data-theme=dark]_&_.ant-modal-container]:border-solid [[data-theme=dark]_&_.ant-modal-container]:border-(--ds-border) [--ds-font-body:LeaderPretendard] [--ds-font-heading:LeaderSuite] font-(family-name:--ds-font-body) [&_.ant-modal-container]:rounded-xl! [&_.ant-modal-container]:p-6! max-sm:[&_.ant-modal-container]:p-4! [&_.ant-modal-body]:max-h-[75svh] [&_.ant-modal-body]:overflow-y-auto',
  button:
    'inline-flex h-[38px] shrink-0 max-sm:min-h-11 items-center justify-center gap-1.5 rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-3.5 text-xs! font-bold! text-(--ds-text) hover:bg-(--ds-subtle) disabled:opacity-50',
  primary:
    'inline-flex h-9 shrink-0 items-center justify-center gap-1.5 rounded-md border border-solid border-(--ds-primary) bg-(--ds-primary) px-3.5 text-xs! font-bold! text-(--ds-primaryText) enabled:hover:bg-(--ds-primaryHover) enabled:active:bg-(--ds-primaryActive) disabled:opacity-50',
  reject:
    'inline-flex h-9 shrink-0 items-center justify-center gap-1.5 overflow-hidden rounded-md border border-solid border-(--ds-border) bg-(--ds-neutralBg) px-3.5 text-xs font-bold leading-5 text-(--ds-neutral)',
  link: 'inline-flex items-center justify-center gap-1 border-0 bg-transparent p-0 text-xs! font-semibold! text-(--ds-link)',
  control:
    'h-[38px] rounded-md border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) px-3 text-[13px] [font-family:inherit] text-(--ds-text) outline-none focus-visible:ring-2 focus-visible:ring-(--ds-focus)',
};
