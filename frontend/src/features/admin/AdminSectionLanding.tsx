interface SectionLink {
  key: string;
  label: string;
  description: string;
  image: string;
  crop: string;
  frame?: string;
}

export function AdminSectionLanding({
  title,
  description,
  links,
  onNavigate,
}: {
  title: string;
  description: string;
  links: readonly SectionLink[];
  onNavigate: (key: string) => void;
}) {
  return (
    <div className="grid min-w-0 gap-9 max-sm:gap-4">
      <header className="grid min-h-32 content-center gap-2 rounded-lg bg-(--ds-brandTintOnPage) px-4 py-6 max-sm:min-h-24">
        <h1 className="m-0 text-[28px] font-bold max-sm:text-2xl">{title}</h1>
        <p className="text-sm text-(--ds-secondary)">{description}</p>
      </header>
      <div className="grid grid-cols-1 items-start gap-6 sm:grid-cols-2 max-sm:gap-3">
        {links.map((item) => (
          <button
            key={item.key}
            type="button"
            onClick={() => onNavigate(item.key)}
            className="flex min-h-28 min-w-0 items-start gap-3 rounded-xl border-0 bg-(--ds-workspaceSurface) px-4 py-6 text-left text-(--ds-text) shadow-(--ds-shadow) hover:bg-(--ds-subtle) max-sm:min-h-20 max-sm:py-4"
          >
            <span className="grid size-14 shrink-0 place-items-center rounded-lg bg-(--ds-brandTintOnSurface)">
              <span className={'relative block overflow-hidden ' + (item.frame ?? 'h-[23px] w-[25px]')}>
                <img src={item.image} alt="" className={'absolute max-w-none ' + item.crop} />
              </span>
            </span>
            <span className="min-w-0 flex-1">
              <strong className="text-[15px]">{item.label}</strong>
              <span className="mt-1 block text-sm leading-5">{item.description}</span>
            </span>
            <span aria-hidden="true">›</span>
          </button>
        ))}
      </div>
    </div>
  );
}
