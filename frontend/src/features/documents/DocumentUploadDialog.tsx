import { useId, useState } from 'react';
import { Alert, Input, Select } from 'antd';
import { CalendarDateField } from '../../shared/design-system/index.ts';
import { FileUploadDialog } from '../../shared/design-system/FileUploadDialog.tsx';

export type DocumentUploadFields = { title: string; typeId: string; effectiveDate: string };

export function DocumentUploadDialog({
  onClose,
  onSave,
  types = [],
  typeError = false,
}: {
  onClose: () => void;
  onSave?: (fields: DocumentUploadFields, file: File) => Promise<string | undefined>;
  types?: { id: string; name: string }[];
  typeError?: boolean;
}) {
  const [title, setTitle] = useState('');
  const [typeId, setTypeId] = useState('');
  const [effectiveDate, setEffectiveDate] = useState('');
  const typeInput = useId();
  const inputClass = 'h-[45px]! rounded-md! text-[13px]!';
  const fieldClass = 'grid gap-2 text-[13px] font-bold';

  return (
    <FileUploadDialog
      title="문서 업로드"
      format="PDF"
      accept=".pdf,application/pdf"
      maxMegabytes={20}
      accepts={(file) => /\.pdf$/i.test(file.name) && (!file.type || file.type === 'application/pdf')}
      typeError="PDF 파일만 올릴 수 있어요. 한글, 워드 문서는 PDF로 저장한 뒤 다시 올려 주세요."
      info="문서 등록은 관리자 권한이 필요합니다. 관리자에게 문서 업로드를 요청해 주세요."
      onClose={onClose}
      uploadDisabled={!title.trim() || !types.some((type) => type.id === typeId) || !effectiveDate}
      onUpload={onSave && ((file) => onSave({ title: title.trim(), typeId, effectiveDate }, file))}
      details={
        <div className="mb-3 grid gap-4">
          {typeError && (
            <Alert title="문서 유형을 불러오지 못했습니다. 업로드 창을 다시 열어 주세요." type="error" showIcon />
          )}
          <label className={fieldClass}>
            문서 이름
            <Input
              className={inputClass}
              maxLength={200}
              placeholder="예: 운영 가이드 라인"
              value={title}
              onChange={(event) => setTitle(event.target.value)}
            />
          </label>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className={fieldClass} htmlFor={typeInput}>
              문서 유형
              <Select
                id={typeInput}
                className={inputClass}
                value={typeId || undefined}
                placeholder="유형 선택"
                options={types.map((type) => ({ value: type.id, label: type.name }))}
                onChange={setTypeId}
              />
            </label>
            <label className={fieldClass}>
              시행일
              <CalendarDateField className={inputClass + ' w-full'} value={effectiveDate} onChange={setEffectiveDate} />
            </label>
          </div>
        </div>
      }
    />
  );
}
