import { useState } from 'react';
import type { ReactNode } from 'react';
import { CourseCsvUploadDialog } from './CourseCsvUploadDialog.tsx';
import { Button } from 'antd';
import { FeedbackState } from '../../../shared/design-system/index.ts';
import back from './assets/csv-back.svg';
import upload from './assets/csv-upload.svg';
import lion from './assets/csv-empty-lion.webp';

export const csvTableClass =
  'overflow-hidden rounded-lg border border-solid border-(--ds-border) [&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead_th]:px-6! [&_.ant-table-thead_th]:py-4! [&_.ant-table-thead_th]:text-xs! [&_.ant-table-thead_th]:leading-[18px]! [&_.ant-table-thead_th]:text-(--ds-secondary)! [&_.ant-table-thead_th]:before:hidden! [&_.ant-table-tbody_tr[data-row-key]_td]:bg-(--ds-overlay)! [&_.ant-table-tbody_tr[data-row-key]_td]:h-[65px]! [&_.ant-table-tbody_tr[data-row-key]_td]:px-6! [&_.ant-table-tbody_tr[data-row-key]_td]:py-2.5! [&_.ant-table-tbody_tr[data-row-key]_td]:text-[13px]! [&_.ant-table-tbody_tr[data-row-key]_td]:leading-5! [&_.ant-table-tbody_tr:last-child_td]:border-b-0!';
export const csvTabsClass =
  '[&_.ant-tabs-nav]:mb-0! [&_.ant-tabs-nav-list]:gap-6 [&_.ant-tabs-tab]:m-0! [&_.ant-tabs-tab]:h-[49px] [&_.ant-tabs-tab]:px-2! [&_.ant-tabs-tab-btn]:text-(--ds-muted)! [[data-theme=light]_&_.ant-tabs-tab:not(.ant-tabs-tab-active)_.ant-tabs-tab-btn]:text-(--ds-disabled)! [&_.ant-tabs-tab-active_.ant-tabs-tab-btn]:font-bold [&_.ant-tabs-tab-active_.ant-tabs-tab-btn]:text-(--ds-overlayText)! [&_.ant-tabs-ink-bar]:h-1! [&_.ant-tabs-ink-bar]:bg-(--ds-brand)!';

const panel =
  'min-w-0 border border-solid border-(--ds-border) bg-(--ds-overlay) p-6 text-(--ds-overlayText) max-[800px]:p-4';

export function CourseCsvLayout({
  file,
  busy,
  rowCount,
  uploadedAt,
  onFile,
  onBack,
  action,
  feedback,
  children,
}: {
  file?: File;
  busy: boolean;
  rowCount?: number;
  uploadedAt?: string;
  onFile: (file: File) => Promise<string | undefined>;
  onBack: () => void;
  action?: ReactNode;
  feedback?: ReactNode;
  children?: ReactNode;
}) {
  const [uploadOpen, setUploadOpen] = useState(false);
  return (
    <div className="grid min-w-0 grid-cols-1 gap-6 pb-4 max-sm:gap-4 min-[1280px]:mx-6">
      <header className={children ? 'grid gap-1.5' : 'grid gap-6'}>
        <button
          type="button"
          aria-label="과정 목록으로"
          disabled={busy}
          onClick={onBack}
          className="w-fit border-0 bg-transparent p-0 [[data-theme=dark]_&]:brightness-0 [[data-theme=dark]_&]:invert"
        >
          <img src={back} alt="" width={24} height={24} />
        </button>
        <div className="grid gap-1.5">
          <h1 className="text-[28px] leading-[42px] font-extrabold text-(--ds-overlayText)">CSV로 일괄 가져오기</h1>
          <p className="text-[13px] leading-[19px] text-(--ds-secondary)">
            실제 데이터를 변경하지 않고 추가·변경 내용과 오류를 먼저 검증합니다.
          </p>
        </div>
      </header>
      <section aria-label="파일 업로드" className={`${panel} grid gap-5 rounded-xl`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-lg leading-[27px] font-extrabold">파일 업로드</h2>
          {action}
        </div>
        <div
          className={`grid justify-items-center gap-2.5 rounded-lg border border-dashed border-(--ds-border) bg-(--ds-workspace) px-6 text-center ${file ? 'py-[18px]' : 'min-h-[148px] content-center py-5'}`}
        >
          {file && (
            <>
              <strong className="max-w-full text-[13px] leading-5 wrap-anywhere">{file.name}</strong>
              <p className="text-xs leading-[18px] text-(--ds-secondary)">
                {rowCount !== undefined && `${rowCount}개 데이터 행 · `}
                {(file.size / 1024).toFixed(1)} KB{uploadedAt && ` · 업로드 ${uploadedAt}`}
              </p>
            </>
          )}
          <Button
            icon={<img src={upload} alt="" width={21} height={21} />}
            disabled={busy}
            onClick={() => setUploadOpen(true)}
            className={`gap-[7px]! rounded-md! bg-(--ds-overlay)! font-bold! ${file ? 'h-[38px]! text-[13px]!' : 'h-[49px]! w-[154px]! text-[15px]!'}`}
          >
            {file ? '파일 다시 선택' : '파일 업로드'}
          </Button>
        </div>
      </section>
      {uploadOpen && <CourseCsvUploadDialog onClose={() => setUploadOpen(false)} onUpload={onFile} />}
      {feedback}
      <section
        aria-label="라인별 미리보기"
        className={`${panel} relative grid content-start gap-3 overflow-hidden rounded-lg ${children || busy ? '' : 'min-h-[505px] max-[800px]:min-h-[360px]'}`}
      >
        <h2 className="text-lg leading-[27px] font-extrabold">라인별 미리보기</h2>
        {busy && !children ? (
          <FeedbackState state="loading" title="CSV를 검증하고 있습니다." />
        ) : (
          children || (
            <>
              <p className="sr-only">CSV 파일을 업로드하면 검증 결과를 표시합니다.</p>
              <div className="pointer-events-none absolute top-[67px] right-[152px] h-[337px] w-[287px] overflow-hidden opacity-30 max-[1100px]:right-auto max-[1100px]:left-1/2 max-[1100px]:-translate-x-1/2 max-[800px]:top-14 max-[800px]:scale-75 max-[800px]:origin-top">
                <div className="relative size-full -scale-x-100">
                  <img
                    src={lion}
                    alt=""
                    className="absolute top-[-20.93%] left-[-25.55%] h-[136.53%] w-[149.22%] max-w-none"
                  />
                </div>
              </div>
            </>
          )
        )}
      </section>
    </div>
  );
}
