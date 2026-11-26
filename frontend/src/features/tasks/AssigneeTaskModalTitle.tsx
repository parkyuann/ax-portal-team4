import backIcon from './assets/task-assignee-back.svg';

export function AssigneeTaskModalTitle({ title, onBack, busy }: { title: string; onBack: () => void; busy: boolean }) {
  return (
    <div className="grid justify-items-start gap-6">
      <button
        type="button"
        aria-label="뒤로 가기"
        disabled={busy}
        onClick={onBack}
        className="grid size-6 place-items-center rounded border-0 bg-transparent p-0 in-data-[theme=dark]:invert"
      >
        <img src={backIcon} alt="" />
      </button>
      <span className="font-(family-name:--ds-font-heading) text-[22px] leading-normal font-extrabold">{title}</span>
    </div>
  );
}
