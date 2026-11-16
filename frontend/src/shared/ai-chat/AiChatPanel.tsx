import { AiChatResultView, type AiChatResult, type AiSource } from './AiChatResultView.tsx';
import { useEffect, useRef, useState } from 'react';
import character from '../layout/assets/ai-character.png';
import closeIcon from './assets/close.svg';
import menuIcon from './assets/menu.svg';
import expandIcon from './assets/expand.svg';
import sendIcon from './assets/send.svg';
import summaryIcon from './assets/summary.svg';
import meetingIcon from './assets/meeting.svg';
import leaveIcon from './assets/leave.svg';
import parcelIcon from './assets/parcel.svg';
import guideIcon from './assets/guide.svg';

const suggestions = [
  ['오늘의 업무 기록 요약해 줘', summaryIcon], ['회의실 예약 방법 정리해 줘', meetingIcon],
  ['휴가 처리하는 법 알려줘', leaveIcon], ['택배 받는 법 찾아줘', parcelIcon],
  ['Lion Time System 사용 방법 알려줘', guideIcon],
];

// 공통 UI만 제공한다. 서버 연결 전 질문과 답변을 생성·저장하지 않는다.
export function AiChatPanel({ onClose, result, onRetry = () => {} }: { onClose: () => void; result?: AiChatResult; onRetry?: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLTextAreaElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [question, setQuestion] = useState('');
  const [notice, setNotice] = useState('');
  const [source, setSource] = useState<AiSource | null>(null);
  const chooseQuestion = (text: string) => { setQuestion(text.slice(0, 300)); setNotice(''); input.current?.focus(); };
  async function copyAnswer(text: string) { try { await navigator.clipboard.writeText(text); setNotice('답변을 복사했습니다.'); } catch { setNotice('복사하지 못했습니다. 브라우저 권한을 확인해 주세요.'); } }
  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null;
    dialog.current?.showModal();
    const element = dialog.current;
    return () => { element?.close(); previous?.focus(); };
  }, []);
  const iconButton = 'flex size-8 shrink-0 items-center justify-center rounded-md border-0 bg-transparent p-0 hover:bg-(--ds-subtle) focus-visible:outline-2 focus-visible:outline-(--ds-focus)';
  return <dialog ref={dialog} aria-labelledby="ai-chat-title" onCancel={event => { event.preventDefault(); onClose(); }} className={`fixed inset-auto right-6 bottom-6 m-0 max-h-[calc(100dvh-32px)] max-w-[calc(100vw-32px)] overflow-hidden rounded-3xl border border-(--ds-border) bg-(--ds-overlay) p-0 text-(--ds-text) shadow-xl backdrop:bg-black/20 max-[600px]:right-4 max-[600px]:bottom-4 ${expanded ? 'h-[calc(100dvh-48px)] w-[960px]' : 'h-[640px] w-[440px]'}`}>
    <div className="flex h-full min-h-0 flex-col gap-4 font-(family-name:--ds-font-body) bg-linear-to-br from-(--ds-overlay) to-(--ds-primaryBg) p-6 max-[600px]:gap-3 max-[600px]:p-4">
      <header className="flex shrink-0 items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-2"><button type="button" className={iconButton} aria-label="대화 메뉴" aria-expanded={menuOpen} aria-controls="ai-chat-menu" onClick={() => setMenuOpen(!menuOpen)}><img src={menuIcon} alt="" /></button><h2 id="ai-chat-title" className="text-base font-bold">LION TIME System</h2></div>
        <div className="flex gap-4"><button type="button" className={iconButton} aria-label={expanded ? '채팅 창 축소' : '채팅 창 확대'} aria-pressed={expanded} onClick={() => setExpanded(!expanded)}><img src={expandIcon} alt="" /></button><button type="button" className={iconButton} aria-label="AI 채팅 닫기" onClick={onClose}><img src={closeIcon} alt="" /></button></div>
      </header>
      {menuOpen && <div id="ai-chat-menu" className="rounded-lg border border-(--ds-border) bg-(--ds-overlay) p-3 text-sm"><button type="button" className="rounded border-0 bg-transparent px-3 py-2 hover:bg-(--ds-subtle)" onClick={() => { setQuestion(''); setNotice(''); setMenuOpen(false); input.current?.focus(); }}>새 질문 작성</button><p className="mt-2 text-(--ds-secondary)">저장된 대화가 없습니다.</p></div>}
      <div className={`min-h-0 flex-1 overflow-y-auto py-1 ${result || source ? "" : "flex flex-col items-center justify-center gap-4"}`}>
        {source ? <section className="flex flex-col gap-4"><button type="button" className="self-start rounded border-0 bg-transparent p-2 text-sm" onClick={() => setSource(null)}>← 답변으로 돌아가기</button><h3 className="m-0 text-lg font-bold">답변 출처</h3><article className="rounded-xl border border-solid border-[#ff6000] bg-(--ds-overlay) p-6"><h4 className="m-0 text-base">{source.title}</h4><p className="mt-2 text-xs text-(--ds-secondary)">{source.location}</p><blockquote className="mx-0 my-4 bg-(--ds-primaryBg) p-3 text-sm leading-[22px]">{source.excerpt}</blockquote>{source.url && /^(https?:\/\/|\/(?!\/))/.test(source.url) && <a className="text-sm text-(--ds-link)" href={source.url} target="_blank" rel="noopener noreferrer">원문 보기</a>}</article></section> : result ? <AiChatResultView result={result} onSource={setSource} onSuggestion={chooseQuestion} onRetry={onRetry} onCopy={copyAnswer} /> : <>
        <div className="flex shrink-0 flex-col items-center gap-2"><div className="flex size-[70px] items-center justify-center rounded-full bg-[#ff6000]"><span className="relative h-[46px] w-[50px] -scale-x-100 overflow-hidden rounded-full"><img src={character} alt="" className="absolute top-[-32.78%] left-[-41.06%] h-[213.78%] w-[180.99%] max-w-none" /></span></div><h3 className="m-0 text-center font-(family-name:--ds-font-heading) text-2xl leading-8 font-bold">무엇을 도와드릴까요?</h3></div>
        <div className="flex w-full shrink-0 flex-col items-center gap-2">{suggestions.map(([label, icon]) => <button type="button" key={label} className="flex min-h-[38px] max-w-full items-center gap-2 rounded-lg border border-solid border-(--ds-border) bg-(--ds-overlay) px-3 py-1.5 text-left font-normal text-sm leading-[21px] focus-visible:outline-2 focus-visible:outline-(--ds-focus)" onClick={() => { setQuestion(label); setNotice(''); input.current?.focus(); }}><img className="shrink-0" src={icon} alt="" /><span className="wrap-anywhere">{label}</span></button>)}</div>
        </>}
      </div>
      <form className="shrink-0 rounded-2xl border border-[#ff6000] bg-(--ds-overlay)" onSubmit={event => { event.preventDefault(); if (question.trim()) setNotice('AI 답변 기능을 준비 중입니다. 질문은 전송되거나 저장되지 않았습니다.'); }}>
        <label htmlFor="ai-chat-question" className="sr-only">AI 질문</label>
        <textarea ref={input} id="ai-chat-question" maxLength={300} rows={1} value={question} onChange={event => { setQuestion(event.target.value); setNotice(''); }} placeholder="궁금한 사항을 입력해주세요." className="block box-border w-full resize-none font-(family-name:--ds-font-body) font-medium leading-[22px] tracking-normal rounded-t-2xl border-0 bg-transparent px-4 pt-4 pb-2 text-base text-(--ds-text) outline-none placeholder:text-(--ds-secondary) focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-(--ds-focus)" />
        <div className="flex items-center justify-between gap-3 px-4 pb-3"><span className="text-sm text-(--ds-secondary)">{question.length} / 300</span><button type="submit" disabled={!question.trim()} aria-label="질문 보내기" className="flex size-11 items-center justify-center rounded-full border-0 bg-[#ff6000] p-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ds-focus) disabled:opacity-40"><img src={sendIcon} alt="" /></button></div>
      </form>
      <p role="status" className="m-0 shrink-0 text-xs text-(--ds-secondary)">{notice || 'AI 답변 연결 준비 중 · 음성 입력은 추후 제공됩니다.'}</p>
    </div>
  </dialog>;
}
