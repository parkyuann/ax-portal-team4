// 업무 상세·취소·이력에서 함께 쓰는 정적 Tailwind 클래스. 색상은 테마 토큰을 따른다.
export const taskUi = {
  assigneeDialog:
    'assignee-task-dialog [&_.ant-modal-container]:rounded-[16px]! [&_.ant-modal-container]:p-8! [&_.ant-modal-container]:shadow-(--ds-shadow)! [&_.ant-modal-body]:max-h-[calc(100svh-209px)] [&_.ant-modal-body]:overflow-y-auto [&_.ant-modal-header]:mb-6! [&_.ant-modal-footer]:mt-6! [&_.ds-status]:rounded-[4px]! [&_.ds-status]:px-2! [&_.ds-status]:py-[3px]! [&_.ds-status]:text-xs! [&_.ds-status]:leading-[1.5]! [&_.ds-status]:font-bold! max-[480px]:[&_.ant-modal-container]:p-5!',
  assigneeFooter:
    'flex flex-wrap justify-end gap-4 [&_.ant-btn]:h-[38px]! [&_.ant-btn]:min-h-0! max-sm:[&_.ant-btn]:h-auto! max-sm:[&_.ant-btn]:min-h-11! [&_.ant-btn]:rounded-[6px]! [&_.ant-btn]:px-3.5! [&_.ant-btn]:text-[13px]! [&_.ant-btn]:font-bold!',
  assigneeTextarea: 'resize-none! rounded-[6px]! bg-(--ds-workspaceSurface)! p-3! text-sm! leading-[1.5]!',
  taskDetailDialog:
    'task-detail-dialog [&_.ant-modal-body]:max-h-[65svh]! [&_.ant-modal-body]:overflow-y-auto! [&_.ant-modal-container]:p-8! [&_.ant-modal-container]:rounded-(--ds-radius-card)! [&_.ant-modal-title]:text-[24px]! [&_.ant-modal-header]:mb-6! [&_.ant-modal-footer]:mt-6! max-[480px]:[&_.ant-modal-container]:p-5!',
  taskDetailContent:
    'task-detail-content grid min-w-0 gap-6 max-sm:gap-4 [&_p]:m-0 [&_h3]:m-0 [&_h4]:m-0 [&_dl]:m-0 [&_dd]:m-0',
  taskDetailMuted: 'task-detail-muted text-sm text-(--ds-secondary)',
  taskDetailStatus: 'task-detail-status flex flex-wrap items-center justify-between gap-3 [&>span:last-child]:text-xs',
  taskDetailHeading: 'task-detail-heading grid gap-3 [&_h3]:text-[24px] [&_h3]:wrap-anywhere [&_p]:text-sm',
  taskDetailFields:
    'task-detail-fields grid grid-cols-2 gap-6 max-[480px]:grid-cols-1 max-[480px]:gap-3 [&_dt]:mb-2 [&_dt]:text-sm [&_dt]:font-bold [&_dd]:min-h-[42px] [&_dd]:rounded-md [&_dd]:border [&_dd]:border-solid [&_dd]:border-(--ds-border) [&_dd]:px-3 [&_dd]:py-2.5 [&_dd]:wrap-anywhere',
  taskDetailDeadline: 'task-detail-deadline grid gap-4 [&_h4]:text-sm',
  taskDetailNotice:
    'task-detail-notice flex items-center gap-2.5 rounded-md bg-(--ds-brandTintOnSurface) p-3.5 text-sm',
  taskCompletion: 'task-completion grid gap-4 [&_label]:font-semibold',
  taskCancelWarning: 'task-cancel-warning flex items-center gap-2.5 rounded-md bg-(--ds-dangerBg) p-3.5',
  taskCancelHistory:
    'task-cancel-history grid gap-4 rounded-lg bg-(--ds-subtle) p-5 [&>p]:flex [&>p]:items-center [&>p]:gap-2 [&>p]:text-sm',
  taskHistory:
    'task-history grid gap-3 [&_h4]:text-sm [&_ol]:m-0 [&_ol]:grid [&_ol]:list-none [&_ol]:gap-4 [&_ol]:p-0 [&_li]:grid [&_li]:gap-2 [&_li]:border-0 [&_li]:border-t [&_li]:border-solid [&_li]:border-(--ds-border) [&_li]:pt-3',
  taskHistoryHeading: 'task-history-heading flex flex-wrap items-baseline gap-2 [&_strong]:text-sm',
  taskHistoryMemo: 'task-history-memo whitespace-pre-wrap wrap-anywhere',
};
