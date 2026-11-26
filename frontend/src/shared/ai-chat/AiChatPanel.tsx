import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { CSSProperties, ReactNode, RefObject } from 'react';
import character from '../../assets/auth/final/a0fc6-small.webp';
import closeIcon from './assets/close.svg';
import menuIcon from './assets/menu.svg';
import expandIcon from './assets/expand.svg';
import sendIcon from './assets/send.svg';
import { chatApi, citationHref, selectedTurn, sourceKey } from './chatApi.ts';
import type { ChatTurn } from './chatApi.ts';
import copyIcon from './assets/copy.svg';
import copyAnswerIcon from './assets/copy-answer.svg';
import infoIcon from './assets/info.svg';
import nextIcon from './assets/next.svg';
import backIcon from './assets/back.svg';

import { useDesignSystem } from '../design-system/DesignSystemProvider.tsx';
import closeDarkIcon from './assets/close-dark.svg';
import menuDarkIcon from './assets/menu-dark.svg';
import expandDarkIcon from './assets/expand-dark.svg';
import sendDarkIcon from './assets/send-dark.svg';
import copyDarkIcon from './assets/copy-dark.svg';
import copyAnswerDarkIcon from './assets/copy-answer-dark.svg';
import infoDarkIcon from './assets/info-dark.svg';
import nextDarkIcon from './assets/next-dark.svg';
import backDarkIcon from './assets/back-dark.svg';
import { ApiError } from '../api/http.ts';

const darkPalette = {
  '--chat-ink': '#f9f9f9',
  '--chat-muted': 'var(--ds-muted)',
  '--chat-card': 'var(--ds-subtle)',
  '--chat-bubble': 'var(--ds-overlay)',
  '--chat-bubble-border': 'var(--ds-border)',
  '--chat-warning-bg': 'rgb(255 153 153 / 20%)',
  '--chat-warning-border': 'var(--ds-danger)',
  '--chat-warning-label': 'var(--ds-danger)',
} as CSSProperties;

const smallButton =
  'inline-flex items-center gap-1 rounded-md border border-(--ds-border) bg-(--ds-overlay) px-3 py-2 text-xs! font-semibold! hover:bg-(--ds-brandTint)';

export function shouldOpenChatAbove(above: number, below: number) {
  return above >= 320 || above >= below;
}

export function AiChatPanel({
  onClose,
  floatingClose,
  businessId,
  history,
  onOpenScreen,
}: {
  onClose: () => void;
  floatingClose?: ReactNode;
  businessId?: string;
  history?: RefObject<ChatTurn[]>;
  onOpenScreen?: (path: string) => boolean;
}) {
  const { resolvedMode } = useDesignSystem();
  const dark = resolvedMode === 'dark';
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLTextAreaElement>(null);
  const [expanded, setExpanded] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [question, setQuestion] = useState('');
  const [notice, setNotice] = useState('');
  const [current, setCurrent] = useState<ChatTurn>();
  const [sourcesOpen, setSourcesOpen] = useState(false);
  const [blocked, setBlocked] = useState(false);
  const [busy, setBusy] = useState(false);
  const pending = useRef<AbortController | null>(null);
  const body = useRef<HTMLDivElement>(null);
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

  useEffect(() => () => pending.current?.abort(), []);
  useEffect(() => {
    body.current?.scrollTo(0, 0);
  }, [current, sourcesOpen, blocked, menuOpen]);

  function saveTurn(turn: ChatTurn) {
    setCurrent(turn);
    if (history && turn.answer.logId) {
      history.current = [turn, ...history.current.filter((item) => item.answer.logId !== turn.answer.logId)].slice(
        0,
        30,
      );
    }
  }

  async function run(action: (signal: AbortSignal) => Promise<void>) {
    if (pending.current) return;
    const controller = new AbortController();
    pending.current = controller;
    setBusy(true);
    setNotice('');
    try {
      await action(controller.signal);
    } catch (error) {
      if (controller.signal.aborted) return;
      if (error instanceof ApiError && error.code === 'PERSONAL_DATA_DETECTED') {
        setQuestion('');
        setBlocked(true);
        setSourcesOpen(false);
      } else if (error instanceof ApiError && error.code === 'ASK_CONTENT_CHANGED') {
        setNotice('답변 근거가 바뀌었습니다. 질문을 다시 보내 주세요.');
      } else {
        setNotice('요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.');
      }
    } finally {
      pending.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  function ask(value: string) {
    const text = value.trim();
    if (!businessId || !text) return;
    setBlocked(false);
    setMenuOpen(false);
    void run(async (signal) => {
      const answer = await chatApi.ask(businessId, text, signal);
      if (signal.aborted) return;
      saveTurn({ question: text, answer });
      setQuestion('');
      setSourcesOpen(false);
    });
  }

  function reset(turn?: ChatTurn) {
    setCurrent(turn);
    setSourcesOpen(false);
    setMenuOpen(false);
    setBlocked(false);
    setQuestion('');
    setNotice('');
    input.current?.focus();
  }

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setNotice('복사했습니다.');
    } catch {
      setNotice('복사할 수 없습니다.');
    }
  }

  const iconButton =
    'flex size-6 shrink-0 items-center justify-center rounded-md border-0 bg-transparent p-0 hover:bg-(--ds-track) focus-visible:outline-2 focus-visible:outline-[#cf5200]';
  const answer = current?.answer;
  const welcome = !current && !blocked && !menuOpen;
  const firstSource = answer?.citations[0];
  const options = answer?.qaChoices.length
    ? answer.qaChoices.map((choice) => ({
        id: choice.qaId,
        label: choice.question,
        selection: { intentId: answer.intentId, qaId: choice.qaId },
      }))
    : (answer?.candidates ?? []).map((candidate) => ({
        id: candidate.intentId,
        label: candidate.name,
        selection: { intentId: candidate.intentId },
      }));
  const needsEvidence = !answer?.text || (dark && options.length > 0);
  const [answerTitle, ...answerDetails] = (answer?.text || '현재 근거로는 답변하기 어려워요.').split(/\r?\n/);

  return (
    <dialog
      ref={dialog}
      style={{ ...(expanded ? undefined : placement), ...(dark ? darkPalette : undefined), colorScheme: resolvedMode }}
      aria-labelledby="ai-chat-title"
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      className={`fixed inset-auto right-6 bottom-6 m-0 max-h-[calc(100dvh-32px)] max-w-[calc(100vw-32px)] rounded-3xl max-sm:inset-0! max-sm:h-dvh! max-sm:w-full! max-sm:max-h-none! max-sm:max-w-none! max-sm:rounded-none border-0 bg-(--ds-overlay) p-0 text-[color:var(--chat-ink,#24272e)] backdrop:bg-black/20 ${dark ? 'shadow-[0_0_0_1px_#ffffff1f,0_8px_24px_#0009,0_20px_60px_#000b]' : 'shadow-[0_5px_16px_#7c889c0d]'} ${floatingClose ? 'overflow-visible' : 'overflow-hidden'} ${expanded ? 'h-[calc(100dvh-48px)] w-240' : 'h-[764px] w-[545px]'}`}
    >
      <div
        className={`flex h-full min-h-0 flex-col gap-9 overflow-hidden rounded-[inherit] p-8 font-(family-name:--ds-font-body) max-[480px]:gap-4 max-[480px]:p-5 max-sm:pb-[max(20px,env(safe-area-inset-bottom))] ${
          welcome &&
          (dark
            ? 'bg-[radial-gradient(ellipse_52%_41%_at_50%_51%,#ffa162cc,#bf794a99_25%,#80503166_50%,#40281933_75%,transparent)]'
            : 'bg-[radial-gradient(ellipse_52%_40%_at_50%_50%,#ff600073,#ff884040_45%,transparent)]')
        }`}
      >
        <header className="flex shrink-0 items-center justify-between gap-2">
          <div className="flex min-w-0 items-center gap-2">
            <button
              type="button"
              className={iconButton}
              aria-label="이전 대화"
              aria-expanded={menuOpen}
              aria-controls={menuOpen ? 'ai-chat-menu' : undefined}
              disabled={busy}
              onClick={() => setMenuOpen(!menuOpen)}
            >
              <img src={dark ? menuDarkIcon : menuIcon} alt="" />
            </button>
            <h2 id="ai-chat-title" className="m-0 truncate text-base font-bold">
              LION TIME System
            </h2>
          </div>
          <div className="flex gap-6 max-sm:gap-3">
            <button
              type="button"
              className={iconButton}
              aria-label={expanded ? '채팅 창 축소' : '채팅 창 확대'}
              aria-pressed={expanded}
              onClick={() => setExpanded(!expanded)}
            >
              <img src={dark ? expandDarkIcon : expandIcon} alt="" />
            </button>
            <button type="button" className={iconButton} aria-label="AI 채팅 닫기" onClick={onClose}>
              <img src={dark ? closeDarkIcon : closeIcon} alt="" />
            </button>
          </div>
        </header>
        <div ref={body} className="min-h-0 flex-1 overflow-y-auto" aria-busy={busy}>
          {menuOpen ? (
            <section id="ai-chat-menu" aria-label="이전 대화" className="grid gap-3">
              <div className="flex items-center justify-between gap-2">
                <h3 className="m-0 text-lg font-bold">이전 대화</h3>
                <button type="button" className={smallButton} onClick={() => reset()}>
                  새 대화
                </button>
              </div>
              {history?.current.length ? (
                history.current.map((turn) => (
                  <button
                    key={turn.answer.logId}
                    type="button"
                    className="truncate rounded-xl border border-(--ds-border) bg-(--ds-overlay) p-3 text-left text-sm hover:bg-(--ds-brandTint)"
                    onClick={() => reset(turn)}
                  >
                    {turn.question}
                  </button>
                ))
              ) : (
                <p className="text-sm text-[color:var(--chat-muted,var(--ds-secondary))]">이전 대화가 없습니다.</p>
              )}
            </section>
          ) : welcome ? (
            <section className="flex min-h-full flex-col items-center justify-center gap-6 py-2">
              <div className="flex flex-col items-center gap-4">
                <div className="flex size-17.5 items-center justify-center rounded-full bg-[#ff6000] shadow-md">
                  <span className="relative h-11.5 w-12.5 -scale-x-100 overflow-hidden rounded-full">
                    <img
                      src={character}
                      alt=""
                      className="absolute top-[-32.78%] left-[-41.06%] h-[213.78%] w-[180.99%] max-w-none"
                    />
                  </span>
                </div>
                <h3 className="m-0 text-center font-(family-name:--ds-font-heading) text-[28px] leading-10 font-extrabold">
                  무엇을 도와드릴까요?
                </h3>
              </div>
            </section>
          ) : blocked ? (
            <div className="grid gap-5">
              <p className="m-0 justify-self-end rounded-xl border border-[color:var(--chat-bubble-border,transparent)] bg-[var(--chat-bubble,#eceef2)] px-3 py-2.5 text-sm">
                개인정보가 포함된 질문
              </p>
              <section className="rounded-xl border border-[color:var(--chat-warning-border,#d94d4d)] bg-[var(--chat-warning-bg,#faeded)] p-6 text-[color:var(--chat-ink,#1c1c1c)]">
                <p className="m-0 flex items-center gap-2 text-xs font-bold text-[color:var(--chat-warning-label,#ab2929)]">
                  <img src={dark ? infoDarkIcon : infoIcon} alt="" />
                  개인정보 감지 · 답변 차단
                </p>
                <h3 className="my-4 text-lg font-bold">개인정보를 지우고 다시 물어보세요.</h3>
                <p className="m-0 text-sm leading-relaxed">
                  주민등록번호 등 민감한 정보를 제외하고 업무 내용만 입력해 주세요.
                </p>
              </section>
            </div>
          ) : sourcesOpen && answer ? (
            <section className="grid gap-5">
              <button
                type="button"
                className="flex w-fit items-center gap-3 border-0 bg-transparent p-0 text-lg! font-bold!"
                onClick={() => setSourcesOpen(false)}
              >
                <img src={dark ? backDarkIcon : backIcon} alt="" />
                답변 출처
              </button>
              <p className="m-0 text-xs text-[color:var(--chat-muted,var(--ds-secondary))]">
                현재 답변의 근거 {answer.citations.length}건
              </p>
              {answer.citations.map((source) => {
                const href = citationHref(source);
                return (
                  <article
                    key={sourceKey(source)}
                    className="grid gap-2.5 rounded-2xl border border-[#ff6000] bg-[var(--chat-card,transparent)] p-6"
                  >
                    <header className="grid gap-1.5">
                      <h3 className="m-0 text-base font-bold wrap-anywhere">{source.title}</h3>
                      <p className="m-0 text-xs text-[color:var(--chat-muted,var(--ds-secondary))]">{source.page}쪽</p>
                    </header>
                    {source.excerpt ? (
                      <blockquote className="m-0 rounded-lg bg-(--ds-brandTint) p-3 text-sm leading-relaxed font-semibold whitespace-pre-wrap wrap-anywhere">
                        {source.excerpt}
                      </blockquote>
                    ) : (
                      <p className="m-0 rounded-lg bg-(--ds-brandTint) p-3 text-sm text-[color:var(--chat-muted,var(--ds-secondary))]">
                        표시할 인용문이 없습니다.
                      </p>
                    )}
                    {href && (
                      <a
                        className={`w-fit rounded-md px-4 py-2 text-sm font-semibold text-white! ${dark ? 'border border-(--ds-brand)' : 'bg-[#c44700]!'}`}
                        href={href}
                        target="_blank"
                        rel="noopener noreferrer"
                      >
                        원문 보기
                      </a>
                    )}
                    <p className="m-0 text-xs text-[color:var(--chat-muted,var(--ds-secondary))]">
                      {href ? 'PDF 뷰어에서 원문을 확인합니다.' : '인용한 파일의 세대를 확인할 수 없습니다.'}
                    </p>
                  </article>
                );
              })}
            </section>
          ) : (
            current &&
            answer && (
              <section className="grid gap-3">
                <div className="grid justify-items-end gap-1.5">
                  <p className="m-0 max-w-full rounded-xl border border-[color:var(--chat-bubble-border,transparent)] bg-[var(--chat-bubble,#eceef2)] px-3 py-2.5 text-base whitespace-pre-wrap wrap-anywhere">
                    {current.question}
                  </p>
                  <button
                    type="button"
                    aria-label="질문 복사"
                    className={iconButton}
                    onClick={() => void copy(current.question)}
                  >
                    <img src={dark ? copyDarkIcon : copyIcon} alt="" />
                  </button>
                </div>
                <article
                  className={`grid gap-4 rounded-xl border p-6 text-[color:var(--chat-ink,#1c1c1c)] ${needsEvidence ? 'border-[color:var(--chat-warning-border,#d94d4d)] bg-[var(--chat-warning-bg,#faeded)]' : 'border-[#ff6000] bg-[var(--chat-card,transparent)]'}`}
                >
                  {needsEvidence && (
                    <p className="m-0 flex items-center gap-2 text-xs font-bold text-[color:var(--chat-warning-label,#ab2929)]">
                      <img src={dark ? infoDarkIcon : infoIcon} alt="" />
                      {answer.text ? '확신도 낮음' : '답변 근거 부족'}
                    </p>
                  )}
                  <h3 className="m-0 text-lg font-bold wrap-anywhere">{answerTitle}</h3>
                  {!!answerDetails.length && (
                    <p className="m-0 text-sm leading-relaxed whitespace-pre-wrap wrap-anywhere">
                      {answerDetails.join('\n').trim()}
                    </p>
                  )}
                  {!answer.text && (
                    <p className="m-0 text-sm leading-relaxed">등록된 답변이나 문서에서 근거를 찾지 못했습니다.</p>
                  )}
                  {answer.text && !options.length && !answer.screenPath && (
                    <button
                      type="button"
                      className={`${iconButton} justify-self-end`}
                      aria-label="답변 복사"
                      onClick={() =>
                        void copy(
                          answer.documentOnly && firstSource?.excerpt
                            ? answer.text + '\n' + firstSource.excerpt
                            : answer.text,
                        )
                      }
                    >
                      <img src={dark ? copyAnswerDarkIcon : copyAnswerIcon} alt="" />
                    </button>
                  )}
                  {firstSource && (
                    <div
                      className={`bg-(--ds-brandTint) p-3 text-sm wrap-anywhere ${dark ? 'rounded-xl' : 'border-l-2 border-[#1c1c1c]'}`}
                    >
                      <strong>{firstSource.title}</strong>
                      <p className="m-0 text-xs text-[color:var(--chat-muted,var(--ds-secondary))]">
                        {firstSource.page}쪽
                      </p>
                      {answer.documentOnly && firstSource.excerpt && (
                        <p className="mb-0 whitespace-pre-wrap">{firstSource.excerpt}</p>
                      )}
                    </div>
                  )}
                  <div className="flex flex-wrap items-center gap-2 empty:hidden">
                    {firstSource && (
                      <button type="button" className={smallButton} onClick={() => setSourcesOpen(true)}>
                        출처 보기
                      </button>
                    )}
                    {answer.screenPath && (
                      <button
                        type="button"
                        className={smallButton}
                        onClick={() => {
                          if (!onOpenScreen?.(answer.screenPath)) setNotice('화면을 찾을 수 없습니다.');
                        }}
                      >
                        업무 화면 열기
                      </button>
                    )}
                    {answer.logId && !answer.qaChoices.length && (
                      <button
                        type="button"
                        className={smallButton}
                        disabled={busy || current.handled === 'reported'}
                        onClick={() =>
                          void run(async (signal) => {
                            await chatApi.report(answer.logId, signal);
                            if (!signal.aborted) saveTurn({ ...current, handled: 'reported' });
                          })
                        }
                      >
                        {current.handled === 'reported'
                          ? '답 없음 기록됨'
                          : answer.text && !options.length
                            ? '답변으로 해결되지 않았어요'
                            : '원하는 답이 없어요'}
                      </button>
                    )}
                  </div>
                </article>
                {!!options.length && (
                  <div className="grid gap-1.5">
                    <h4 className="m-0 text-sm font-bold">
                      {answer.qaChoices.length ? '해당하는 항목을 선택해 주세요' : '관련 질문으로 다시 물어보세요'}
                    </h4>
                    <ul aria-label="관련 질문" className="m-0 grid list-none gap-1.5 p-0">
                      {options.map(({ id, label, selection }) => (
                        <li key={id}>
                          <button
                            type="button"
                            disabled={busy || !answer.logId || Boolean(current.handled)}
                            className={`flex w-full items-center justify-between gap-2 rounded-xl border px-3 py-2.5 text-left text-sm! leading-5! hover:bg-(--ds-brandTint) ${dark ? 'border-(--ds-border) bg-(--ds-subtle)' : 'border-[#ff6000] bg-(--ds-overlay)'}`}
                            onClick={() =>
                              void run(async (signal) => {
                                const selected = await chatApi.select(answer.logId, selection, signal);
                                if (!signal.aborted) saveTurn(selectedTurn(current.question, selected));
                              })
                            }
                          >
                            {label}
                            <img src={dark ? nextDarkIcon : nextIcon} alt="" />
                          </button>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}
              </section>
            )
          )}
        </div>
        <div className="relative shrink-0">
          <p
            role="status"
            className="absolute bottom-full m-0 pb-1 text-xs text-[color:var(--chat-muted,var(--ds-secondary))]"
          >
            {busy ? '답변을 확인하고 있어요.' : notice || (!businessId ? '로그인 후 AI 질문을 보낼 수 있어요.' : '')}
          </p>
          <form
            className="flex min-h-32 flex-col justify-between rounded-2xl border border-[#ff6000] bg-(--ds-overlay) px-6 pt-5 pb-3"
            onSubmit={(event) => {
              event.preventDefault();
              ask(question);
            }}
          >
            <label htmlFor="ai-chat-question" className="sr-only">
              AI 질문
            </label>
            <textarea
              ref={input}
              id="ai-chat-question"
              maxLength={1000}
              rows={1}
              readOnly={busy || menuOpen}
              value={question}
              onChange={(event) => {
                setQuestion(event.target.value);
                setNotice('');
              }}
              onKeyDown={(event) => {
                if (
                  event.key !== 'Enter' ||
                  event.shiftKey ||
                  event.nativeEvent.isComposing ||
                  event.nativeEvent.keyCode === 229
                )
                  return;
                event.preventDefault();
                if (!event.repeat && !event.currentTarget.readOnly) event.currentTarget.form?.requestSubmit();
              }}
              placeholder="궁금한 사항을 입력해주세요."
              className="block w-full resize-none rounded border-0 bg-transparent py-1 font-(family-name:--ds-font-body) text-base text-[color:var(--chat-ink,#1c1c1c)] placeholder:text-[color:var(--chat-muted,var(--ds-secondary))] focus:outline-none!"
            />
            <div className="flex items-center justify-between gap-3">
              <span className="text-sm text-[color:var(--chat-muted,var(--ds-secondary))]">
                {question.length} / 1000
              </span>
              <button
                type="submit"
                disabled={!businessId || !question.trim() || busy || menuOpen}
                aria-label="질문 보내기"
                className={`flex size-11 items-center justify-center rounded-full p-0 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-(--ds-focus) ${dark ? 'border border-[#ff6000] bg-transparent hover:bg-(--ds-brandTint)' : 'border-0 bg-[#ff6000]'}`}
              >
                <img src={dark ? sendDarkIcon : sendIcon} alt="" />
              </button>
            </div>
          </form>
        </div>
      </div>
      {floatingClose}
    </dialog>
  );
}
