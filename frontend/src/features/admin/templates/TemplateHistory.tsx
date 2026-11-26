import { useState, type ReactNode } from 'react';
import { FeedbackState } from '../../../shared/design-system/index.ts';
import { compareTemplates, templateRevisions, type Template } from '../../courses/templateVersions.ts';
import backIcon from './assets/back.svg';
import infoIcon from './assets/info.svg';

export function TemplateHistory({ rows, tabs, onBack }: { rows: Template[]; tabs: ReactNode; onBack: () => void }) {
  const [selectedId, setSelectedId] = useState(rows[0]?.id);
  const selected = rows.find((row) => row.id === selectedId) ?? rows[0];
  const [expanded, setExpanded] = useState<number>();
  const versions = selected ? templateRevisions(selected).reverse() : [];

  return (
    <section className="ds-workspace-surface rounded-xl px-[3.46%] pt-9 pb-7 max-sm:p-4">
      <button type="button" aria-label="템플릿 목록으로" onClick={onBack} className="block border-0 bg-transparent p-0">
        <img className="block dark:invert" src={backIcon} alt="" />
      </button>
      <h1 className="m-0 mt-1.5! font-(family-name:--ds-font-heading) text-lg leading-[27px] font-extrabold">
        템플릿 버전 이력 관리
      </h1>
      <div className="mt-5">{tabs}</div>
      <div className="my-3 flex min-h-10 items-center gap-1 rounded-xl bg-(--ds-brandTintOnSurface) px-3 py-2 text-[13px]">
        <img src={infoIcon} alt="" className="shrink-0" />
        <span>
          템플릿 수정 사항은 '신규 개설 과정'부터 적용되며, 이미 운영 중인 과정은 개설 당시의 템플릿 버전을 그대로
          유지합니다.
        </span>
      </div>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="m-0 text-[17px] leading-[26px] font-bold">버전 타임라인</h2>
        {selected && rows.length > 1 && (
          <label className="flex items-center gap-2 text-[13px]">
            템플릿
            <select
              className="max-w-64 rounded-md border border-(--ds-border) bg-(--ds-workspaceSurface) px-2 py-1 text-(--ds-text)"
              value={selected.id}
              onChange={(event) => {
                setSelectedId(event.target.value);
                setExpanded(undefined);
              }}
            >
              {rows.map((row) => (
                <option key={row.id} value={row.id}>
                  {row.key} · {row.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      {!versions.length ? (
        <FeedbackState state="empty" title="표시할 템플릿 버전이 없습니다." />
      ) : (
        <ol className="relative m-0 grid list-none gap-4 p-0 pl-6 before:absolute before:top-[22px] before:bottom-[62px] before:left-[5px] before:w-px before:bg-(--ds-border)">
          {versions.map((version, index) => {
            const previous = versions[index + 1];
            const changes = previous ? compareTemplates(previous, version) : [];
            const open = index === 0 || expanded === version.version;
            return (
              <li
                key={version.version}
                className="relative grid min-h-[84px] gap-2 rounded-xl border border-(--ds-border) px-6 py-3 text-[13px] before:absolute before:top-[15px] before:-left-[25px] before:size-3 before:rounded-full before:bg-(--ds-muted) first:before:bg-(--ds-brand)"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-1">
                    <strong>v{version.version}</strong>
                    <span
                      className={
                        'ds-status rounded px-2 py-[3px] text-xs font-bold ' +
                        (index === 0
                          ? 'bg-(--ds-successBg) text-(--ds-success)'
                          : 'bg-(--ds-neutralBg) text-(--ds-neutral)')
                      }
                    >
                      {index === 0 ? '현재 적용 중' : previous ? '이전 버전' : '초기 버전'}
                    </span>
                  </div>
                  <span className="text-(--ds-secondary)">
                    {version.key} · {version.name}
                  </span>
                </div>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span>
                    {previous
                      ? `변경 요약: ${changes.map((change) => change.label).join(', ') || '변경 없음'}`
                      : version.version === 1
                        ? '템플릿 최초 등록'
                        : '저장된 템플릿 버전'}
                  </span>
                  {index > 0 && (
                    <button
                      type="button"
                      aria-expanded={open}
                      onClick={() => setExpanded(open ? undefined : version.version)}
                      className="rounded-md border border-(--ds-border) bg-(--ds-workspaceSurface) px-3 py-1 hover:bg-(--ds-subtle)"
                    >
                      {open ? '접기' : '상세보기'}
                    </button>
                  )}
                </div>
                {open && changes.length > 0 && (
                  <div className="overflow-hidden rounded-lg border border-(--ds-border)">
                    <h3 className="m-0 bg-(--ds-brandTintOnSurface) p-3 text-[13px] font-bold">
                      v{previous.version} 대비 변경 상세
                    </h3>
                    <ul className="m-0 list-none p-0">
                      {changes.map((change) => (
                        <li
                          key={change.key}
                          className="flex min-h-14 items-center gap-4 border-t border-(--ds-border) px-3 py-2"
                        >
                          <span className="ds-status shrink-0 rounded bg-(--ds-dangerBg) px-2 py-1 text-xs font-bold text-(--ds-danger)">
                            수정
                          </span>
                          <span>
                            {change.label} · {change.before} → {change.after}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}
                {index > 0 && open && !changes.length && (
                  <p className="m-0 text-(--ds-secondary)">
                    {version.name} · {version.stage}
                  </p>
                )}
              </li>
            );
          })}
        </ol>
      )}
      {versions.length === 1 && (
        <div className="mt-3 text-[13px] text-(--ds-secondary)">
          현재 적용 중인 버전만 조회할 수 있습니다. 과거 이력과 버전 복원은 서버에서 지원하지 않습니다.
        </div>
      )}
    </section>
  );
}
