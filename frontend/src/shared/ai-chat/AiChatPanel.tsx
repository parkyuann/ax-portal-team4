import { useLayoutEffect, useRef, useState } from 'react';
import type { CSSProperties, ReactNode } from 'react';
import character from '../layout/assets/ai-character.png';
import closeIcon from './assets/close.svg';
import menuIcon from './assets/menu.svg';
import expandIcon from './assets/expand.svg';
import sendIcon from './assets/send.svg';



export function submitPreviewQuestion(event: { preventDefault: () => void }, question: string, notify: (message: string) => void) { event.preventDefault(); if (question.trim()) notify('AI 답변 기능을 준비 중입니다. 질문은 전송되거나 저장되지 않았습니다.'); }

export function shouldOpenChatAbove(above: number, below: number) {
  return above >= 320 || above >= below;
}

// 공통 UI만 제공한다. 서버 연결 전 질문과 답변을 생성·저장하지 않는다.
export function AiChatPanel({ onClose, floatingClose }: { onClose: () => void; floatingClose?: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLTextAreaElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [question, setQuestion] = useState('');
  const [notice, setNotice] = useState('');
  const [placement, setPlacement] = useState<CSSProperties>();
  useLayoutEffect(() => {
    const previous = document.activeElement as HTMLElement | null;
    const element = dialog.current;
    element?.showModal();
    const anchor = element?.querySelector('[data-ai-chat-anchor]');
    function placePanel() {
      if (!anchor) return;
      const { top, bottom, right } = anchor.getBoundingClientRect();
      const { clientWidth, clientHeight } = document.documentElement;
      const gap = 12;
      const edge = 16;
      const above = top - gap - edge;
      const below = clientHeight - bottom - gap - edge;
      const openAbove = shouldOpenChatAbove(above, below);
      setPlacement({
        top: openAbove ? 'auto' : bottom + gap,
        bottom: openAbove ? clientHeight - top + gap : 'auto',
        right: clientWidth - right,
        maxHeight: Math.max(0, openAbove ? above : below),
        maxWidth: right - edge,
      });
    }
    placePanel();
    if (anchor) window.addEventListener('resize', placePanel);
    return () => {
      if (anchor) window.removeEventListener('resize', placePanel);
      element?.close();
      previous?.focus();
    };
  }, []);
  const iconButton = 'flex size-8 shrink-0 items-center justify-center rounded-md border-0 bg-transparent p-0 hover:bg-(--ds-subtle) focus-visible:outline-2 focus-visible:outline-(--ds-focus)';
  return <dialog ref={dialog} style={placement} aria-labelledby="ai-chat-title" onCancel={event => { event.preventDefault(); onClose(); }} className={`fixed inset-auto right-6 bottom-6 m-0 max-h-[calc(100dvh-32px)] max-w-[calc(100vw-32px)] rounded-3xl border border-(--ds-border) bg-(--ds-overlay) p-0 text-(--ds-text) shadow-xl backdrop:bg-black/20 max-[600px]:right-4 max-[600px]:bottom-4 ${floatingClose ? 'overflow-visible' : 'overflow-hidden'} ${expanded ? 'h-[calc(100dvh-48px)] w-240' : 'h-160 w-110'}`}>
    <div className="flex h-full min-h-0 flex-col gap-4 overflow-hidden rounded-[inherit] font-(family-name:--ds-font-body) bg-linear-to-br from-(--ds-overlay) to-(--ds-primaryBg) p-6 max-[600px]:gap-3 max-[600px]:p-4">
      <header className="flex shrink-0 items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-2"><button type="button" className={iconButton} aria-label="대화 메뉴" aria-expanded={menuOpen} aria-controls="ai-chat-menu" onClick={() => setMenuOpen(!menuOpen)}><img src={menuIcon} alt="" /></button><h2 id="ai-chat-title" className="truncate text-base font-bold">LION TIME System</h2></div>
        <div className="flex gap-4"><button type="button" className={iconButton} aria-label={expanded ? '채팅 창 축소' : '채팅 창 확대'} aria-pressed={expanded} onClick={() => setExpanded(!expanded)}><img src={expandIcon} alt="" /></button><button type="button" className={iconButton} aria-label="AI 채팅 닫기" onClick={onClose}><img src={closeIcon} alt="" /></button></div>
      </header>
      {menuOpen && <div id="ai-chat-menu" className="rounded-lg border border-(--ds-border) bg-(--ds-overlay) p-3 text-sm"><button type="button" className="rounded border-0 bg-transparent px-3 py-2 hover:bg-(--ds-subtle)" onClick={() => { setQuestion(''); setNotice(''); setMenuOpen(false); input.current?.focus(); }}>새 질문 작성</button><p className="mt-2 text-(--ds-secondary)">저장된 대화가 없습니다.</p></div>}
      <div className="flex min-h-0 flex-1 flex-col items-center justify-center gap-4 overflow-y-auto py-1">
        <div className="flex shrink-0 flex-col items-center gap-2"><div className="flex size-17.5 items-center justify-center rounded-full bg-(--ds-brand)"><span className="relative h-11.5 w-12.5 -scale-x-100 overflow-hidden rounded-full"><img src={character} alt="" className="absolute top-[-32.78%] left-[-41.06%] h-[213.78%] w-[180.99%] max-w-none" /></span></div><h3 className="m-0 text-center font-(family-name:--ds-font-heading) text-2xl leading-8 font-bold">무엇을 도와드릴까요?</h3></div>
        <p className="text-center text-sm text-(--ds-secondary)">등록된 Q&A와 문서에서 답변을 찾습니다.</p>
      </div>
      <form className="shrink-0 rounded-2xl border border-(--ds-brand) bg-(--ds-overlay)" onSubmit={event => { submitPreviewQuestion(event, question, setNotice); }}>
        <label htmlFor="ai-chat-question" className="sr-only">AI 질문</label>
        <textarea ref={input} id="ai-chat-question" maxLength={1000} rows={1} value={question} onChange={event => { setQuestion(event.target.value); setNotice(''); }} placeholder="궁금한 사항을 입력해주세요." className="block box-border w-full resize-none font-(family-name:--ds-font-body) font-medium leading-5.5 tracking-normal rounded-t-2xl border-0 bg-transparent px-4 pt-4 pb-2 text-base text-(--ds-text) outline-none placeholder:text-(--ds-secondary) focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-(--ds-focus)" />
        <div className="flex items-center justify-between gap-3 px-4 pb-3"><span className="text-sm text-(--ds-secondary)">{question.length} / 1000</span><button type="submit" disabled={!question.trim()} aria-label="질문 보내기" className="flex size-11 items-center justify-center rounded-full border-0 bg-(--ds-brand) p-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ds-focus) disabled:opacity-40"><img src={sendIcon} alt="" /></button></div>
      </form>
      <p role="status" className="m-0 shrink-0 text-xs text-(--ds-secondary)">{notice || 'AI 답변 연결 준비 중 · 음성 입력은 추후 제공됩니다.'}</p>
    </div>
    {floatingClose}
  </dialog>;
}
