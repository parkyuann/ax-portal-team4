export function PageLayout({
  title,
  description,
  actions,
  children,
}: {
  title: React.ReactNode;
  description?: React.ReactNode;
  actions?: React.ReactNode;
  children?: React.ReactNode;
}) {
  return (
    <div className="ds-page">
      <a className="ds-skip-link" href="#page-content">
        본문으로 바로가기
      </a>
      <header className="ds-page-header">
        <div>
          <h1>{title}</h1>
          {description && <p className="ds-muted">{description}</p>}
        </div>
        <div className="ds-page-actions">{actions}</div>
      </header>
      <main id="page-content" className="ds-page-content" tabIndex={-1}>
        {children}
      </main>
    </div>
  );
}
