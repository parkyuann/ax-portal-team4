import { useEffect, useState } from 'react';
import { Alert, Button, Checkbox, Input } from 'antd';
import { DocumentUploadDialog } from '../../documents/DocumentUploadDialog.tsx';
import { DocumentEditionManager } from '../../documents/DocumentEditionManager.tsx';
import type { DocumentUploadFields } from '../../documents/DocumentUploadDialog.tsx';
import { DocumentReader } from '../../leader/LeaderDocuments.tsx';
import type { LeaderDataSource } from '../../leader/leaderData.ts';
import { editionLabels } from '../../documents/documentApi.ts';
import { type LeaderDocument } from '../../documents/documentApi.ts';
import uploadIcon from './assets/upload.svg';
import searchIcon from './assets/search.svg';
import downloadIcon from './assets/download.svg';
import openIcon from './assets/open.svg';
import previousIcon from './assets/previous.svg';
import nextIcon from './assets/next.svg';
import { AdminChatbotLayout } from '../chatbot/AdminChatbotLayout.tsx';
import { FeedbackState } from '../../../shared/design-system/index.ts';
import { ApiError, request } from '../../../shared/api/http.ts';
import { type Page } from '../../../shared/api/page.ts';
import { type Lookup, lookupApi } from '../../../shared/api/lookupApi.ts';
import { documentApi } from '../../documents/documentApi.ts';

const darkIcon = '[[data-theme=dark]_&]:invert';

function documentFileSummary(row: LeaderDocument) {
  return [
    row.sourceType === 'FILE' ? 'PDF' : '외부 링크',
    row.pageCount ? row.pageCount + '쪽' : null,
    row.fileSize != null ? (row.fileSize / 1024 ** 2).toFixed(1) + ' MB' : null,
  ]
    .filter(Boolean)
    .join(' · ');
}

const updatedDate = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul' });

function formatUpdatedDate(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : updatedDate.format(date).replaceAll('-', '.') + '.';
}

export function AdminDocuments({
  source,
  businessId,
  onNavigate,
}: {
  source: LeaderDataSource;
  businessId?: string;
  onNavigate: (menu: string) => void;
}) {
  const [page, setPage] = useState(1);
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [data, setData] = useState<Page<LeaderDocument>>();
  const [loadError, setLoadError] = useState(false);
  const [checked, setChecked] = useState<string[]>([]);
  const [downloading, setDownloading] = useState(false);
  const [selected, setSelected] = useState<string>();
  const [revision, reload] = useState(0);
  const [upload, setUpload] = useState(false);
  const [error, setError] = useState('');
  const [types, setTypes] = useState<Lookup[]>([]);
  const [typeError, setTypeError] = useState(false);

  useEffect(() => {
    const timeout = setTimeout(() => {
      setQuery(search.trim());
      setPage(1);
      setChecked([]);
    }, 250);
    return () => clearTimeout(timeout);
  }, [search]);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError(false);
    setData(undefined);
    source
      .documents(query, page, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setData(result);
      })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true);
      });
    return () => controller.abort();
  }, [source, page, query, revision]);

  useEffect(() => {
    if (!upload || !businessId) return;
    const controller = new AbortController();
    setTypes([]);
    setTypeError(false);
    lookupApi
      .list('document-types', businessId, controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) setTypes(result.items.filter((item) => item.active));
      })
      .catch(() => {
        if (!controller.signal.aborted) setTypeError(true);
      });
    return () => controller.abort();
  }, [businessId, upload]);

  async function save(fields: DocumentUploadFields, file: File) {
    if (!businessId) return '업로드할 사업을 선택해 주세요.';
    try {
      const body = new FormData();
      Object.entries({ ...fields, title: fields.title.trim(), businessId, sourceType: 'FILE' }).forEach(
        ([key, value]) => body.set(key, value),
      );
      body.set('file', file);
      await request('/admin/documents', { method: 'POST', body });
      setPage(1);
      reload((value) => value + 1);
    } catch (cause) {
      if (cause instanceof ApiError && cause.code === 'FILE_TOO_LARGE')
        return '파일이 20MB를 넘어 올릴 수 없어요. 용량을 줄이거나 다른 파일을 선택해 주세요.';
      if (cause instanceof ApiError && cause.code === 'UNSUPPORTED_MEDIA_TYPE')
        return 'PDF 형식을 확인할 수 없어요. 올바른 PDF 파일을 다시 선택해 주세요.';
      return cause instanceof Error ? cause.message : 'PDF를 업로드하지 못했습니다.';
    }
  }

  function canDownload(row: LeaderDocument) {
    return Boolean(businessId && row.active && row.sourceType === 'FILE' && row.fileName && !row.fileRemovedAt);
  }

  async function download(row: LeaderDocument) {
    try {
      const url = URL.createObjectURL(await documentApi.file(row.id));
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = row.fileName ?? row.title + '.pdf';
      anchor.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'PDF를 다운로드하지 못했습니다.');
    }
  }

  async function downloadChecked() {
    setError('');
    setDownloading(true);
    try {
      for (const row of data?.items ?? []) {
        if (checked.includes(row.id) && canDownload(row)) await download(row);
      }
    } finally {
      setDownloading(false);
    }
  }

  if (selected)
    return <DocumentReader key={selected} source={source} id={selected} admin onClose={() => setSelected(undefined)} />;

  const rows = data?.items ?? [];
  const downloadable = rows.filter((row) => canDownload(row));
  const selectedCount = downloadable.filter((row) => checked.includes(row.id)).length;

  function movePage(next: number) {
    setPage(next);
    setChecked([]);
  }

  return (
    <AdminChatbotLayout active="guidelines" onNavigate={onNavigate}>
      <section aria-labelledby="guideline-title" className="grid min-w-0 gap-5 2xl:ml-1">
        <header className="flex flex-wrap items-center justify-between gap-5">
          <div>
            <h1 id="guideline-title" className="m-0 text-[28px] leading-10 font-bold">
              가이드라인 PDF 문서 목록
            </h1>
            <p className="mt-1.5 text-[13px] leading-5 text-(--ds-secondary)">
              업무 가이드라인의 문서 버전과 갱신 정보를 관리하고 웹앱 뷰어로 확인합니다.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            {businessId && (
              <DocumentEditionManager businessId={businessId} onChanged={() => reload((value) => value + 1)} />
            )}
            <Button
              type="primary"
              className="h-9.5! rounded-md! px-3.5!"
              icon={<img src={uploadIcon} alt="" />}
              disabled={!businessId}
              onClick={() => {
                setError('');
                setUpload(true);
              }}
            >
              PDF 업로드
            </Button>
          </div>
        </header>
        {error && !upload && <Alert type="error" title={error} showIcon />}
        <section
          aria-labelledby="guideline-list-title"
          className="grid min-w-0 gap-5 rounded-xl border border-solid border-(--ds-border) bg-(--ds-workspaceSurface) p-6 max-[640px]:p-4"
        >
          <div className="flex items-center justify-between gap-3">
            <h2 id="guideline-list-title" className="m-0 text-lg leading-7 font-bold">
              가이드라인 문서
            </h2>
            {data && <span className="text-xs text-(--ds-secondary)">전체 {data.totalElements}개</span>}
          </div>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <Input
              aria-label="문서명 검색"
              placeholder="문서명 검색"
              className="h-9.5 min-w-0 flex-1 max-sm:basis-full rounded-lg!"
              prefix={<img src={searchIcon} alt="" />}
              allowClear
              value={search}
              maxLength={200}
              onChange={(event) => setSearch(event.target.value)}
            />
            <Button
              className="h-9.5! rounded-md! px-3!"
              icon={<img src={downloadIcon} alt="" className={darkIcon} />}
              iconPlacement="end"
              disabled={!selectedCount}
              loading={downloading}
              onClick={() => void downloadChecked()}
            >
              선택한 문서 다운로드
            </Button>
          </div>
          {loadError ? (
            <FeedbackState state="error" onRetry={() => reload((value) => value + 1)} />
          ) : !data ? (
            <FeedbackState state="loading" />
          ) : !rows.length ? (
            <FeedbackState state="empty" title="조건에 맞는 문서가 없습니다." />
          ) : (
            <div
              className="overflow-x-auto rounded-lg border border-solid border-(--ds-border)"
              tabIndex={0}
              role="region"
              aria-label="가이드라인 문서 표"
            >
              <table
                aria-labelledby="guideline-list-title"
                className="w-full min-w-[552px] xl:min-w-205 table-fixed border-collapse text-left text-[13px] leading-5"
              >
                <colgroup>
                  <col className="w-[92px] max-xl:w-11 xl:w-[10.5%]" />
                  <col className="w-[21%] max-xl:w-auto" />
                  <col className="max-xl:w-13" />
                  <col className="max-xl:w-18" />
                  <col className="max-xl:w-24" />
                  <col className="max-xl:w-26" />
                </colgroup>
                <thead className="bg-(--ds-brandTintOnSurface) text-xs text-(--ds-secondary) [&_th]:h-10.5 [&_th]:px-2 xl:[&_th]:px-6 [&_th]:font-semibold">
                  <tr>
                    <th scope="col" className="px-3! xl:px-6!">
                      <Checkbox
                        className="whitespace-nowrap text-xs! text-(--ds-secondary)!"
                        checked={selectedCount > 0 && selectedCount === downloadable.length}
                        indeterminate={selectedCount > 0 && selectedCount < downloadable.length}
                        disabled={!downloadable.length || downloading}
                        onChange={(event) => setChecked(event.target.checked ? downloadable.map((row) => row.id) : [])}
                      >
                        <span className="max-xl:sr-only">전체 선택</span>
                      </Checkbox>
                    </th>
                    <th scope="col">문서명</th>
                    <th scope="col">버전</th>
                    <th scope="col">업무 영역</th>
                    <th scope="col">갱신 정보</th>
                    <th scope="col">뷰어</th>
                  </tr>
                </thead>
                <tbody className="[&_td]:h-14.25 [&_td]:border-0 [&_td]:border-t [&_td]:border-solid [&_td]:border-(--ds-border) [&_td]:px-2 xl:[&_td]:px-6 [&_td]:py-1.5">
                  {rows.map((row) => (
                    <tr key={row.id}>
                      <td className="text-center">
                        <Checkbox
                          aria-label={row.title + ' 선택'}
                          checked={checked.includes(row.id)}
                          disabled={!canDownload(row) || downloading}
                          onChange={(event) =>
                            setChecked((previous) =>
                              event.target.checked ? [...previous, row.id] : previous.filter((id) => id !== row.id),
                            )
                          }
                        />
                      </td>
                      <td className="wrap-anywhere">
                        <strong>{row.title}</strong>
                        {row.editionState && (
                          <span className="text-xs text-(--ds-secondary)">{editionLabels[row.editionState]}</span>
                        )}
                        <div className="text-xs text-(--ds-secondary)">{documentFileSummary(row)}</div>
                      </td>
                      <td>v{row.version}</td>
                      <td>—</td>
                      <td>{formatUpdatedDate(row.fileReplacedAt ?? row.createdAt)}</td>
                      <td>
                        <Button
                          className="h-8.25! rounded-md! bg-(--ds-workspaceSurface)! px-2! text-xs! text-(--ds-text)!"
                          icon={<img src={openIcon} alt="" className={darkIcon} />}
                          iconPlacement="end"
                          aria-label={row.title + ' 문서 열기'}
                          onClick={() => setSelected(row.id)}
                        >
                          문서 열기
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {data && data.totalPages > 0 && (
            <nav aria-label="문서 목록 페이지" className="flex h-6 items-center justify-center">
              <Button
                type="text"
                className="size-6! p-0!"
                aria-label="이전 페이지"
                disabled={page <= 1}
                icon={<img src={previousIcon} alt="" className={darkIcon} />}
                onClick={() => movePage(page - 1)}
              />
              <span className="w-5 text-center text-[13px] font-bold" aria-current="page">
                {page}
              </span>
              <Button
                type="text"
                className="size-6! p-0!"
                aria-label="다음 페이지"
                disabled={page >= data.totalPages}
                icon={<img src={nextIcon} alt="" className={darkIcon} />}
                onClick={() => movePage(page + 1)}
              />
            </nav>
          )}
        </section>
        {upload && (
          <DocumentUploadDialog onClose={() => setUpload(false)} onSave={save} types={types} typeError={typeError} />
        )}
      </section>
    </AdminChatbotLayout>
  );
}
