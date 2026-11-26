import type { ReactNode } from 'react';

export const settingsTableClass =
  '[&_.ant-table-container]:overflow-hidden [&_.ant-table-container]:rounded-lg! [&_.ant-table-container]:border [&_.ant-table-container]:border-(--ds-border) [&_.ant-table]:bg-(--ds-workspaceSurface)! [&_.ant-table-thead>tr>th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead>tr>th]:text-xs [&_.ant-table-thead>tr>th]:text-(--ds-secondary)! [&_.ant-table-thead>tr>th::before]:hidden [&_.ant-pagination]:justify-center! [&_.ant-pagination]:mb-0! [&_.ant-pagination-item]:border-0! [&_.ant-pagination-item]:bg-transparent!';

export function AdminSettingsPanel({
  title,
  extra,
  children,
  className = '',
}: {
  title: string;
  extra?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section
      className={
        'flex min-w-0 flex-col gap-5 rounded-xl border border-(--ds-border) bg-(--ds-workspaceSurface) p-4 sm:p-6 [&_.ant-btn]:rounded-md [&_.ant-input]:rounded-md [&_.ant-input]:bg-(--ds-workspaceSurface) [&_.ant-picker]:rounded-md [&_.ant-picker]:bg-(--ds-workspaceSurface) [&_.ant-select]:rounded-md [&_.ant-select]:bg-(--ds-workspaceSurface) ' +
        className
      }
    >
      <div className="flex items-center justify-between gap-3">
        <h2 className="m-0 text-lg font-extrabold">{title}</h2>
        {extra}
      </div>
      {children}
    </section>
  );
}
