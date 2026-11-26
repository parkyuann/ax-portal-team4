import { useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { Button, ConfigProvider, Modal } from 'antd';
import { useDesignSystem } from './DesignSystemProvider.tsx';
import closeIcon from './file-upload-assets/close.svg';
import uploadIcon from './file-upload-assets/upload.svg';
import fileIcon from './file-upload-assets/file.svg';
import errorIcon from './file-upload-assets/error.svg';

const megabyte = 1024 * 1024;
const buttonClass = 'h-[38px]! rounded-md! px-5! text-[13px]! font-bold!';
export function FileUploadDialog({
  title,
  format,
  accept,
  maxMegabytes,
  accepts,
  typeError,
  info,
  details,
  uploadDisabled,
  onClose,
  onUpload,
}: {
  title: string;
  format: string;
  accept: string;
  maxMegabytes: number;
  accepts: (file: File) => boolean;
  typeError: string;
  info?: string;
  details?: ReactNode;
  uploadDisabled?: boolean;
  onClose: () => void;
  onUpload?: (file: File) => Promise<string | undefined>;
}) {
  const { getContainer } = useDesignSystem();
  const picker = useRef<HTMLInputElement>(null);
  const pending = useRef(false);
  const [file, setFile] = useState<File>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const invalid = !file
    ? undefined
    : !accepts(file)
      ? { label: format + '가 아님', message: typeError }
      : file.size > maxMegabytes * megabyte
        ? {
            label: maxMegabytes + 'MB 초과',
            message: `파일이 ${maxMegabytes}MB를 넘어 올릴 수 없어요. 용량을 줄이거나 다른 파일을 선택해 주세요.`,
          }
        : !file.size
          ? { label: '빈 파일', message: '빈 파일입니다. 내용이 들어 있는 파일을 선택해 주세요.' }
          : undefined;
  const limit = `${format}만 업로드 가능 · 파일 크기 ${maxMegabytes}MB 이내`;
  const message = invalid?.message || error;

  function select(file?: File) {
    if (!file || pending.current) return;
    setFile(file);
    setError('');
  }

  async function upload() {
    if (!onUpload || !file || invalid || uploadDisabled || pending.current) return;
    pending.current = true;
    setBusy(true);
    setError('');
    try {
      const failure = await onUpload(file);
      if (failure) setError(failure);
      else onClose();
    } catch {
      setError('파일을 업로드하지 못했습니다. 다시 시도해 주세요.');
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return (
    <Modal
      open
      centered
      width={580}
      getContainer={getContainer}
      footer={null}
      mask={{ closable: false }}
      keyboard={!busy}
      closable={!busy}
      onCancel={onClose}
      title={<span className="font-(family-name:--ds-font-heading) text-2xl leading-9 font-extrabold">{title}</span>}
      closeIcon={<img src={closeIcon} alt="" className="[[data-theme=dark]_&]:invert" />}
      className="[&_.ant-modal-container]:rounded-2xl! [&_.ant-modal-container]:p-8! max-sm:[&_.ant-modal-container]:p-5! [&_.ant-modal-header]:mb-5! [&_.ant-modal-close]:top-8! [&_.ant-modal-close]:right-8! max-sm:[&_.ant-modal-close]:top-5! max-sm:[&_.ant-modal-close]:right-5!"
    >
      {!onUpload ? (
        <div className="grid gap-4">
          <p className="m-0 text-sm">{info}</p>
          <p className="m-0 text-[13px] text-(--ds-muted)">{limit}</p>
          <Button className={buttonClass + ' justify-self-end'} onClick={onClose}>
            확인
          </Button>
        </div>
      ) : (
        <div className="grid gap-2">
          <ConfigProvider componentDisabled={busy}>{details}</ConfigProvider>
          <span className="text-[13px] font-bold">파일</span>
          <input
            ref={picker}
            type="file"
            aria-label={format + ' 파일'}
            accept={accept}
            hidden
            disabled={busy}
            onChange={(event) => {
              select(event.currentTarget.files?.[0]);
              event.currentTarget.value = '';
            }}
          />
          <div
            onDragOver={(event) => event.preventDefault()}
            onDrop={(event) => {
              event.preventDefault();
              select(event.dataTransfer.files[0]);
            }}
          >
            {file ? (
              <div
                className={`flex min-h-[75px] flex-wrap items-center justify-between gap-3 rounded-lg border border-solid px-5 py-3 ${message ? 'border-(--ds-danger) bg-(--ds-dangerBg)' : 'border-(--ds-border) bg-(--ds-subtle)'}`}
              >
                <div className="flex min-w-0 items-center gap-3">
                  <img src={fileIcon} alt="" className="shrink-0 [[data-theme=dark]_&]:invert" />
                  <div className="min-w-0">
                    <strong className="block text-[15px] wrap-anywhere">{file.name}</strong>
                    <span className={message ? 'text-(--ds-danger)' : 'text-(--ds-muted)'}>
                      {file.size >= megabyte
                        ? (file.size / megabyte).toFixed(1) + 'MB'
                        : (file.size / 1024).toFixed(1) + 'KB'}
                      {invalid && ' · ' + invalid.label}
                    </span>
                  </div>
                </div>
                <Button disabled={busy} className="h-[38px]!" onClick={() => picker.current?.click()}>
                  다른 파일 선택
                </Button>
              </div>
            ) : (
              <div className="grid min-h-[134px] content-center justify-items-center gap-2 rounded-lg border border-solid border-(--ds-border) bg-(--ds-subtle) p-4 text-center text-[13px]">
                <img src={uploadIcon} alt="" className="mb-1" />
                <div className="font-bold">
                  {format} 파일을 끌어 놓거나{' '}
                  <button
                    type="button"
                    onClick={() => picker.current?.click()}
                    className="border-0 bg-transparent p-0 [font-family:inherit] font-bold text-(--ds-brand) underline"
                  >
                    파일 선택
                  </button>
                </div>
                <span>{limit}</span>
              </div>
            )}
          </div>
          {message && (
            <p role="alert" className="m-0 flex items-start gap-1.5 text-[13px] text-(--ds-danger)">
              <img src={errorIcon} alt="" className="mt-0.5 shrink-0" />
              {message}
            </p>
          )}
          {file && <p className="m-0 text-[13px] text-(--ds-muted)">{limit}</p>}
          <div className="mt-3 flex justify-end gap-4">
            <Button className={buttonClass} disabled={busy} onClick={onClose}>
              취소
            </Button>
            <Button
              type="primary"
              className={buttonClass}
              disabled={!file || !!invalid || uploadDisabled}
              loading={busy}
              onClick={() => void upload()}
            >
              업로드
            </Button>
          </div>
        </div>
      )}
    </Modal>
  );
}
