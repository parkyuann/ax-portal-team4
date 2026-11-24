import { LeaderIcon } from './LeaderIcon.tsx';
import { useEffect, useState } from 'react';
import { Alert, Modal, Pagination } from 'antd';
import { FeedbackState, useDesignSystem } from '../../shared/design-system/index.ts';
import type { LeaderDataSource } from './leaderData.ts';
import { documentExternalUrl } from './leaderDocuments.ts';
import type { DocumentPreviewPage } from './leaderDocuments.ts';
import { LeaderLoadState, useLeaderLoad } from './leaderView.tsx';
import { leaderUi as ui } from './leaderUi.ts';
import stickers from './assets/document-stickers.png';
import stickersAlt from './assets/document-stickers-alt.png';
import next from './assets/next.svg';
import assigneeBack from './assets/assignee-document-back.svg';
import assigneeDownload from './assets/assignee-document-download.svg';

function DocumentIcon({ index = 0, small = false }: { index?: number; small?: boolean }) {
  const sizes = ['size-8', 'h-8 w-[30px]', 'h-[35px] w-[29px]', 'h-8 w-[30px]', 'h-[31px] w-[33px]'];
  const crops = [
    'h-[380.67%] left-[-20.45%] top-[-27.14%] w-[581.82%]',
    'h-[263.24%] left-[-207.08%] top-[-80.46%] w-[418.53%]',
    'h-[249.76%] left-[-118.77%] top-[-72.68%] w-[450.44%]',
    'h-[256%] left-[-8.31%] top-[-77%] w-[411.8%]',
    'h-[525.13%] left-[-475.71%] top-[-221.54%] w-[731.43%]',
  ];
  const slot = index >= 0 && index < 5 ? index : 0;
  return <span className={`flex shrink-0 items-center justify-center rounded-lg bg-(--ds-brandTint) ${small ? 'size-[45px]' : 'size-14'}`}><span className={`relative overflow-hidden ${sizes[slot]}`}><img alt="" src={slot === 0 || slot === 4 ? stickers : stickersAlt} className={`absolute max-w-none ${crops[slot]}`} /></span></span>;
}

type DocumentSource = Pick<LeaderDataSource, 'documents' | 'document' | 'documentFile' | 'presentation'>;

export function LeaderDocuments({ source, allowUpload = true, assignee = false }: { source: DocumentSource; allowUpload?: boolean; assignee?: boolean }) {
  const { getContainer } = useDesignSystem();
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [selectedId, select] = useState<string | undefined>(() => new URLSearchParams(location.search).get('documentId') ?? undefined);
  const [uploadInfo, showUpload] = useState(false);
  useEffect(() => { const timer = setTimeout(() => { setSearch(query); setPage(1); }, 250); return () => clearTimeout(timer); }, [query]);
  const result = useLeaderLoad(signal => source.documents(search, page, signal), [source, search, page]);
  const activeDocuments = result.data?.items.filter(doc => doc.active) ?? [];
  function open(id?: string) {
    select(id);
    const url = new URL(location.href);
    if (id) url.searchParams.set('documentId', id); else url.searchParams.delete('documentId');
    history.replaceState(history.state, '', url);
  }
  if (selectedId) return <DocumentReader key={selectedId} source={source} assignee={assignee} id={selectedId} onClose={() => open(undefined)} />;
  return <div className="leader-document-list grid gap-9 px-[100px] py-9 max-[1400px]:px-10 max-[800px]:px-4">
    <header className="grid min-h-32 content-center gap-2.5 rounded-md bg-(--ds-brandTint) px-3.5 py-7"><h1 className="m-0 text-[28px] font-bold leading-[42px]">문서</h1><p className="text-[13px]">업무에 필요한 문서를 확인할 수 있어요.</p></header>
    <div className="flex flex-wrap items-center justify-between gap-4"><label className={`${ui.control} flex w-[64%] min-w-[220px] max-w-full items-center gap-2`}><LeaderIcon name="search" /><input className="w-full min-w-0 border-0 bg-transparent p-0 text-sm text-(--ds-text) outline-none" aria-label="문서 검색" placeholder="문서명 검색" value={query} maxLength={200} onChange={event => setQuery(event.target.value)} /></label>{allowUpload && <button className={ui.button} onClick={() => showUpload(true)}>문서 업로드<LeaderIcon name="download" /></button>}</div>
    <LeaderLoadState {...result} />
    {result.data && (activeDocuments.length ? <div className="grid grid-cols-3 gap-6 max-[1100px]:grid-cols-2 max-[650px]:grid-cols-1">{activeDocuments.map((doc, index) => {
      const presentation = source.presentation?.documents?.[doc.id];
      return <button type="button" key={doc.id} className={`${ui.card} flex min-h-[116px] w-full items-start gap-3 border-0 text-left text-(--ds-text) hover:outline-1 hover:outline-(--ds-border)`} onClick={() => open(doc.id)}>
        <DocumentIcon index={presentation?.icon ?? index % 5} /><span className="grid min-w-0 flex-1 gap-1"><strong className="text-[15px] font-bold leading-[23px]">{doc.title}</strong><span className="text-[13px] leading-5">{presentation?.description ?? `시행일 ${doc.effectiveDate}`}</span><span className="text-[11px] leading-[17px] text-(--ds-muted)">{doc.sourceType === 'LINK' ? '외부 링크' : 'PDF'} · {doc.pageCount ? `총 ${doc.pageCount}쪽` : '쪽수 정보 없음'}</span></span><img src={next} alt="" />
      </button>;
    })}</div> : <FeedbackState state="empty" title="조건에 맞는 문서가 없습니다." />)}
    {result.data && result.data.totalPages > 1 && <Pagination className={`${ui.pagination} flex justify-center`} current={page} pageSize={6} total={result.data.totalElements} showSizeChanger={false} onChange={setPage} />}
    <Modal open={uploadInfo} title="문서 업로드" getContainer={getContainer} onCancel={() => showUpload(false)} footer={<button className={ui.button} onClick={() => showUpload(false)}>확인</button>}><p>문서 등록은 관리자 권한이 필요합니다. 관리자에게 문서 업로드를 요청해 주세요.</p></Modal>
  </div>;
}

export function DocumentReader({ source, id, onClose, assignee = false }: { source: DocumentSource; id: string; assignee?: boolean; onClose: () => void }) {
  const { resolvedMode } = useDesignSystem();
  const useAssigneeAssets = assignee && resolvedMode !== 'dark';
  const [page, setPage] = useState(1);
  const [objectUrl, setObjectUrl] = useState<string>();
  const [downloadError, setDownloadError] = useState('');
  const detail = useLeaderLoad(signal => source.document(id, signal), [source, id]);
  const doc = detail.data;
  const preview = source.presentation?.documents?.[id];
  const file = useLeaderLoad(signal => doc?.active && doc.sourceType === 'FILE' && !doc.fileRemovedAt && !preview ? source.documentFile(id, signal) : Promise.resolve(null), [source, id, doc?.active, doc?.sourceType, doc?.fileRemovedAt, Boolean(preview)]);
  useEffect(() => {
    if (!file.data) { setObjectUrl(undefined); return; }
    const url = URL.createObjectURL(file.data);
    setObjectUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [file.data]);
  const pageCount = preview?.pages.length ?? doc?.pageCount ?? 1;
  const pages = Array.from({ length: Math.min(5, pageCount) }, (_, index) => Math.min(Math.max(1, page - 2), Math.max(1, pageCount - 4)) + index);
  async function download() {
    setDownloadError('');
    try {
      const blob = file.data ?? await source.documentFile(id, new AbortController().signal);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a'); anchor.href = url; anchor.download = doc?.fileName?.replace(/[\\/:*?"<>|]/g, '_') ?? 'document.pdf';
      anchor.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) { setDownloadError(error instanceof Error ? error.message : '다운로드하지 못했습니다.'); }
  }
  const external = doc?.sourceType === 'LINK' ? documentExternalUrl(doc.url) : null;
  return <div className="leader-document-reader grid gap-6 px-[240px] py-9 max-[1500px]:px-16 max-[900px]:px-4">
    <div className="flex items-center justify-between gap-3"><button className={`flex items-center border-0 bg-transparent p-0 font-bold text-(--ds-text) ${assignee ? "gap-[11px] text-[15px]" : "gap-3 text-sm"}`} onClick={onClose}>{useAssigneeAssets ? <img src={assigneeBack} alt="" /> : <LeaderIcon name="back" />}전체 문서</button><button className={assignee ? "inline-flex h-[38px] items-center gap-1 rounded-md border border-solid border-(--ds-border) bg-(--ds-overlay) px-3 text-[13px] font-semibold text-(--ds-text) hover:bg-(--ds-subtle) disabled:opacity-50" : ui.button} disabled={!doc || doc.sourceType !== 'FILE' || !doc.active || Boolean(doc.fileRemovedAt)} onClick={download}>문서 다운로드{useAssigneeAssets ? <img src={assigneeDownload} alt="" /> : <LeaderIcon name="download" />}</button></div>
    <LeaderLoadState {...detail} />
    {downloadError && <Alert type="error" title={downloadError} closable onClose={() => setDownloadError('')} />}
    {doc && !doc.active && <FeedbackState state="error" title="열람할 수 없는 문서입니다." />}
    {doc?.active && <>
      <header className={assignee ? "flex min-h-[93px] min-w-0 flex-wrap items-end justify-between gap-3 rounded-lg bg-(--ds-overlay) p-6 shadow-(--ds-shadow)" : `${ui.card} flex min-h-[93px] flex-wrap items-center justify-between gap-4`}><div className="flex items-center gap-3"><DocumentIcon small index={assignee ? 0 : preview?.icon} /><h1 className="m-0 text-2xl font-bold">{doc.title}</h1></div><span className="self-end text-xs text-(--ds-muted)">시행일 {doc.effectiveDate} · {doc.pageCount ? `총 ${doc.pageCount}쪽` : '쪽수 정보 없음'}</span></header>
      {doc.sourceType === 'LINK' ? external ? <a className={ui.button} href={external} target="_blank" rel="noopener noreferrer">외부 문서 열기</a> : <FeedbackState state="error" title="안전한 문서 링크를 확인할 수 없습니다." /> : doc.fileRemovedAt ? <FeedbackState state="error" title="문서 파일이 제거되었습니다." /> : <>
        <LeaderLoadState {...file} />
        {(preview || objectUrl) && <div className={`grid min-w-0 grid-cols-[152px_minmax(0,1fr)] items-start gap-5 max-[800px]:grid-cols-[88px_minmax(0,1fr)] ${assignee ? "max-[800px]:gap-2" : "h-[704px]"}`}>
          <aside className="h-[704px] overflow-y-auto rounded-lg border border-solid border-(--ds-border) bg-(--ds-overlay) p-4 max-[800px]:p-2"><h2 className="mb-4! text-[13px] font-bold">페이지 이동</h2><div className={assignee ? "grid justify-items-center gap-4" : "grid gap-5"}>{pages.map(value => <button key={value} className="grid justify-items-center gap-2 border-0 bg-transparent p-0 text-xs text-(--ds-secondary)" aria-label={`${value}쪽으로 이동`} aria-current={page === value ? 'page' : undefined} onClick={() => setPage(value)}><span className={`relative h-[112px] w-[90px] overflow-hidden rounded border border-solid bg-(--ds-subtle) max-[800px]:w-[60px] ${page === value ? 'border-(--ds-brand)' : 'border-(--ds-border)'}`}>{preview ? <PreviewPage page={preview.pages[value - 1]} number={value} count={pageCount} title={doc.title} mini /> : <iframe src={`${objectUrl}#page=${value}&toolbar=0&navpanes=0&view=FitH`} title={`${value}쪽 미리보기`} tabIndex={-1} className="pointer-events-none h-full w-full border-0" />}</span><span className={page === value ? 'text-(--ds-brand)' : ''}>{value}</span></button>)}</div></aside>
          <div className={assignee ? "min-w-0 rounded-lg bg-(--ds-border) p-6 shadow-(--ds-shadow) max-[800px]:p-2" : "h-[704px] min-w-0 rounded-lg border border-solid border-(--ds-border) bg-(--ds-overlay) p-6 shadow-(--ds-shadow) max-[800px]:p-2"}><div className={assignee ? "h-[620px] overflow-auto border border-solid border-(--ds-border) bg-white text-neutral-900" : "h-full overflow-auto bg-white text-neutral-900"}>{preview ? <PreviewPage page={preview.pages[page - 1]} title={doc.title} number={page} count={pageCount} /> : <iframe className="h-full w-full border-0" title={`${doc.title} ${page}쪽`} src={`${objectUrl}#page=${page}&toolbar=0&navpanes=0&view=FitH`} />}</div></div>
        </div>}
      </>}
    </>}
  </div>;
}
function PreviewPage({ page, title, number, count, mini = false }: { page: DocumentPreviewPage; title: string; number: number; count: number; mini?: boolean }) {
  return <article aria-hidden={mini || undefined} className={`relative bg-white px-14 py-12 text-neutral-900 ${mini ? 'h-[850px] w-[680px] origin-top-left scale-[.13]' : 'h-full min-h-[600px] min-w-[520px]'}`}>
    <p className="mb-6! text-[10px] text-slate-500">LION TIME · {title}</p><h2 className="mb-6! border-0 border-b-2 border-solid border-neutral-600 pb-6 text-2xl font-bold">{page.heading}</h2>
    {page.sections.map(section => <section key={section.title} className="mb-8 grid gap-3"><h3 className="m-0 text-lg font-bold">{section.title}</h3>{section.lines.map(line => <p key={line} className="text-[13px] leading-6">{line}</p>)}</section>)}
    <footer className="absolute right-14 bottom-10 left-14 flex justify-between text-[10px] text-slate-500"><span>{title} · 화면 검수용 예시</span><span>{number} / {count}</span></footer>
  </article>;
}
