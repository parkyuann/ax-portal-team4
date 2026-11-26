// 인증 화면에서 반복되는 Ant Design 조합만 공유한다. 화면 배치는 각 TSX의 Tailwind 클래스로 관리한다.
export const authUi = {
  card: 'm-0 flex w-full flex-col rounded-2xl border-0 bg-[var(--auth-card)] px-[var(--auth-card-padding)] py-[calc(48*var(--auth-scale))] text-[var(--auth-text)] [box-shadow:var(--auth-card-shadow)] max-[800px]:mx-auto max-[800px]:max-w-[554px] max-[800px]:px-6 max-[800px]:py-8',
  formLabels:
    '[&_.ant-form-item-label]:pb-[calc(8*var(--auth-scale))]! [&_.ant-form-item-label>label]:h-auto! [&_.ant-form-item-label>label]:[font-family:var(--ds-font-heading)]! [&_.ant-form-item-label>label]:text-[length:calc(18*var(--auth-scale))]! [&_.ant-form-item-label>label]:font-bold! [&_.ant-form-item-label>label]:leading-[1.5556]! [&_.ant-form-item-label>label]:text-[var(--auth-text)]!',
  input:
    'min-h-[calc(52*var(--auth-scale))]! rounded-md! border-[var(--auth-input-border)]! bg-[var(--auth-input)]! p-[calc(12*var(--auth-scale))]! text-[length:calc(16*var(--auth-scale))]! text-[var(--auth-text)]! [&_input]:bg-transparent! [&_input]:text-inherit! [&_input]:[font-size:inherit]! [&_input::placeholder]:text-[var(--auth-placeholder)]! placeholder:text-[var(--auth-placeholder)]!',
  primaryButton:
    'border-(--auth-brand)! bg-(--auth-brand)! text-(--ds-primaryText)! shadow-none! enabled:hover:border-(--ds-brandHover)! enabled:hover:bg-(--ds-brandHover)!',
  secondaryButton: 'border-[var(--auth-border)]! bg-[var(--auth-secondary)]! text-[var(--auth-secondary-text)]!',
  actions:
    'mt-[calc(12*var(--auth-scale))] flex w-full flex-wrap justify-between gap-2 [&_.ant-btn]:h-[calc(48*var(--auth-scale))]! [&_.ant-btn]:rounded-md! [&_.ant-btn]:px-3.5! [&_.ant-btn]:text-[length:calc(14*var(--auth-scale))]! [&_.ant-btn]:font-bold! [&_.ant-btn]:shadow-none!',
  caption: 'text-[length:calc(12*var(--auth-scale))] leading-normal text-[var(--auth-muted)]',
  textLink: 'border-0 bg-transparent p-0 text-inherit! hover:underline',
};
