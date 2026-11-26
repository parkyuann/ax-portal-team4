import { useEffect, useState, type ReactNode } from 'react';
import { Alert, Button, Select } from 'antd';
import type { AuthContext } from '../../auth/types.ts';
import { AdminSettingsPanel } from './AdminSettingsPanel.tsx';
import downloadIcon from './assets/download.svg';
import chevronIcon from './assets/chevron.svg';
import checkedIcon from './assets/checked.svg';
import fixedCheckIcon from './assets/fixed-check.svg';
import { AdminSettingsRestore } from './AdminSettingsRestore.tsx';
import { request } from '../../../shared/api/http.ts';
import { queryString } from '../../../shared/api/page.ts';

const kinds = [
  { value: 'templates', label: '할 일 템플릿' },
  { value: 'lists', label: '사업·조직·영역 기준 정보' },
  { value: 'settings', label: '시스템 설정값 (공휴일 등)' },
  { value: 'intents', label: 'Chatbot 의도/예시 질문' },
  { value: 'qa', label: 'Q&A 데이터' },
] as const;
const allKinds = kinds.map(({ value }) => value);
type Kind = (typeof allKinds)[number];
type ExportFile = { name: string; url: string };
const scopeClass = 'h-12 w-full rounded-md! border-(--ds-border)! bg-(--ds-workspaceSurface)! font-normal';
const stepClass = 'mb-5 text-[17px] font-bold';

function ExportCheck({
  checked,
  partial,
  disabled,
  onChange,
  children,
}: {
  checked: boolean;
  partial?: boolean;
  disabled?: boolean;
  onChange?: (checked: boolean) => void;
  children: ReactNode;
}) {
  return (
    <label className="relative inline-flex min-h-5 items-center gap-2.5 text-[13px]">
      <input
        type="checkbox"
        className="peer sr-only"
        checked={checked}
        aria-checked={partial ? 'mixed' : undefined}
        ref={(input) => {
          if (input) input.indeterminate = Boolean(partial);
        }}
        disabled={disabled}
        onChange={(event) => onChange?.(event.target.checked)}
      />
      <span
        aria-hidden="true"
        className="grid size-5 shrink-0 place-items-center rounded peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-(--ds-focus)"
      >
        {checked || partial ? (
          <img src={disabled || partial ? fixedCheckIcon : checkedIcon} alt="" />
        ) : (
          <span className="size-5 rounded border border-(--ds-border)" />
        )}
      </span>
      {children}
    </label>
  );
}

export function AdminSettingsExport({
  businessId,
  businesses,
}: {
  businessId: string;
  businesses: AuthContext['availableBusinesses'];
}) {
  const [target, setTarget] = useState(businessId);
  const [selected, setSelected] = useState<Kind[]>(['settings']);
  const [files, setFiles] = useState<ExportFile[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => () => files.forEach(({ url }) => URL.revokeObjectURL(url)), [files]);

  async function download() {
    setBusy(true);
    setError('');
    setFiles([]);
    try {
      const bundles = await Promise.all(
        selected.map(async (kind) => ({
          name: 'settings-' + kind + '.json',
          data: await request('/admin/export?' + queryString({ kind, businessId: target || undefined })),
        })),
      );
      const ready = bundles.map(({ name, data }) => ({
        name,
        url: URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' })),
      }));
      setFiles(ready);
      if (ready.length === 1) {
        const link = document.createElement('a');
        link.href = ready[0].url;
        link.download = ready[0].name;
        link.click();
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : '설정 파일을 내려받지 못했습니다.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="grid min-w-0 grid-cols-1 gap-5">
      <AdminSettingsPanel
        title="설정 내보내기"
        className="[&_.ant-btn]:h-[38px]! [&_.ant-btn]:rounded-md! [&_.ant-btn]:px-3.5! [&_.ant-btn]:text-[13px]"
      >
        <fieldset className="m-0 min-w-0 border-0 p-0">
          <legend className={stepClass}>1. 내보낼 범위</legend>
          <div className="grid min-w-0 max-w-sm gap-3 xl:px-6">
            <label className="grid gap-2 text-[13px] font-bold">
              대상 사업 *
              <Select
                className={scopeClass}
                suffixIcon={<img src={chevronIcon} alt="" />}
                value={target}
                onChange={(value) => {
                  setTarget(value);
                  setFiles([]);
                }}
                disabled={busy}
                options={[
                  { value: '', label: '사업 전체' },
                  ...businesses.map(({ id, name }) => ({ value: id, label: name })),
                ]}
              />
            </label>
          </div>
        </fieldset>
        <fieldset className="m-0 min-w-0 border-0 p-0">
          <legend className={stepClass}>2. 포함할 데이터 항목</legend>
          <div className="grid justify-items-start gap-4 sm:px-6">
            <ExportCheck
              checked={selected.length === kinds.length}
              partial={selected.length > 0 && selected.length < kinds.length}
              disabled={busy}
              onChange={(checked) => {
                setSelected(checked ? allKinds : []);
                setFiles([]);
              }}
            >
              전체 선택
            </ExportCheck>
            <div className="flex flex-wrap gap-x-6 gap-y-3 sm:px-6">
              {kinds.map(({ value, label }) => (
                <ExportCheck
                  key={value}
                  checked={selected.includes(value)}
                  disabled={busy}
                  onChange={(checked) => {
                    setSelected((current) =>
                      checked ? [...current, value] : current.filter((item) => item !== value),
                    );
                    setFiles([]);
                  }}
                >
                  {label}
                </ExportCheck>
              ))}
            </div>
          </div>
        </fieldset>
        {error && <Alert type="error" showIcon title={error} />}
        <div className="flex justify-end">
          <Button
            type="primary"
            icon={<img src={downloadIcon} alt="" />}
            disabled={!selected.length}
            loading={busy}
            onClick={() => void download()}
          >
            JSON 다운로드
          </Button>
        </div>
        {files.length > 1 && (
          <div className="flex min-w-0 flex-wrap justify-end gap-3 wrap-anywhere" aria-label="준비된 JSON 파일">
            {files.map(({ name, url }) => (
              <a key={name} href={url} download={name}>
                {name}
              </a>
            ))}
          </div>
        )}
      </AdminSettingsPanel>
      <AdminSettingsRestore kinds={kinds} />
    </div>
  );
}
