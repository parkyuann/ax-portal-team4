import { FileUploadDialog } from '../../../shared/design-system/FileUploadDialog.tsx';

export function CourseCsvUploadDialog({
  onClose,
  onUpload,
}: {
  onClose: () => void;
  onUpload: (file: File) => Promise<string | undefined>;
}) {
  return (
    <FileUploadDialog
      title="CSV 파일 업로드"
      format="CSV"
      accept=".csv,text/csv"
      maxMegabytes={10}
      accepts={(file) => /\.csv$/i.test(file.name)}
      typeError="CSV 파일만 올릴 수 있어요. 파일 형식을 변경해 주세요."
      onClose={onClose}
      onUpload={onUpload}
    />
  );
}
