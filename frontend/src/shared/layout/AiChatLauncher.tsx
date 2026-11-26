import { useId, useImperativeHandle, useRef, useState } from 'react';
import type { PointerEvent, ReactNode, Ref } from 'react';
import dragCharacter from '../../assets/auth/final/a0fc6-small.webp';
import aiCharacter from './assets/ai-character.png';
import introTail from './assets/ai-intro-tail.svg';
import hintTail from './assets/ai-hint-tail.svg';
import moveIcon from './assets/ai-move.svg';
import closeIcon from './assets/ai-close.svg';

const introStorageKey = 'ax-portal.ai-launcher-intro-dismissed';
const positionStorageKey = 'ax-portal.ai-launcher-bottom';
const launcherSize = 70;
const edgeGap = 16;
const dragThreshold = 5;

function readPosition() {
  try {
    const position = window.localStorage.getItem(positionStorageKey);
    return parseSavedPosition(position);
  } catch {
    return null;
  }
}

export function parseSavedPosition(position: string | null) {
  if (position === null) return null;
  const bottom = Number(position);
  return Number.isFinite(bottom) && bottom >= edgeGap ? bottom : null;
}

export function clampPosition(bottom: number, viewportHeight: number) {
  const maxBottom = Math.max(edgeGap, viewportHeight - launcherSize - edgeGap);
  return Math.min(maxBottom, Math.max(edgeGap, Math.round(bottom)));
}

function readIntroPreference() {
  try {
    return window.localStorage.getItem(introStorageKey) === 'true';
  } catch {
    return false;
  }
}

export function AiChatLauncher({
  resetPositionRef,
  chatOpen,
  onOpen,
  onClose,
  renderChat,
}: {
  resetPositionRef?: Ref<() => void>;
  chatOpen: boolean;
  onOpen: () => void;
  onClose: () => void;
  renderChat: (floatingClose: ReactNode) => ReactNode;
}) {
  const [introDismissed, setIntroDismissed] = useState(readIntroPreference);
  const [noticeOpen, setNoticeOpen] = useState(false);
  const [noticeBelow, setNoticeBelow] = useState(false);
  const [skipIntro, setSkipIntro] = useState(false);
  const [savedBottom, setSavedBottom] = useState(readPosition);
  const [dragPosition, setDragPosition] = useState<{ start: number; current: number } | null>(null);
  const pointer = useRef<{ id: number; startY: number; startBottom: number } | null>(null);
  const suppressClick = useRef(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const noticeId = useId();
  useImperativeHandle(
    resetPositionRef,
    () => () => {
      setSavedBottom(null);
      try {
        window.localStorage.removeItem(positionStorageKey);
      } catch {
        // The launcher still resets for the current page.
      }
    },
    [],
  );
  const visible = noticeOpen && !chatOpen && !dragPosition;
  const bottom = dragPosition?.current ?? savedBottom;
  const positionClass =
    'fixed right-[100px] bottom-[60px] max-[800px]:right-4 max-[800px]:bottom-4 max-sm:bottom-(--chat-min-bottom)';
  const positionStyle =
    bottom === null
      ? undefined
      : { bottom: `clamp(var(--chat-min-bottom,16px), ${bottom}px, max(16px, calc(100dvh - 86px)))` };
  const buttonClass =
    'workspace-ai relative flex size-[70px] items-center justify-center rounded-full border-0 bg-(--ds-brand) p-0 shadow-lg focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-(--ds-focus)';

  function startDrag(event: PointerEvent<HTMLButtonElement>) {
    if (!event.isPrimary || event.button !== 0 || chatOpen) return;
    suppressClick.current = false;
    pointer.current = {
      id: event.pointerId,
      startY: event.clientY,
      startBottom: document.documentElement.clientHeight - event.currentTarget.getBoundingClientRect().bottom,
    };
    event.currentTarget.setPointerCapture(event.pointerId);
  }

  function moveDrag(event: PointerEvent<HTMLButtonElement>) {
    const start = pointer.current;
    if (!start || start.id !== event.pointerId) return;
    const distance = event.clientY - start.startY;
    if (!suppressClick.current && Math.abs(distance) < dragThreshold) return;
    suppressClick.current = true;
    closeNotice();
    setDragPosition({
      start: start.startBottom,
      current: clampPosition(start.startBottom - distance, document.documentElement.clientHeight),
    });
  }

  function finishDrag(event: PointerEvent<HTMLButtonElement>, save: boolean) {
    const start = pointer.current;
    if (!start || start.id !== event.pointerId) return;
    pointer.current = null;
    setDragPosition(null);
    if (!save || !suppressClick.current) return;
    const position = clampPosition(
      start.startBottom + start.startY - event.clientY,
      document.documentElement.clientHeight,
    );
    setSavedBottom(position);
    try {
      window.localStorage.setItem(positionStorageKey, String(position));
    } catch {
      // The chosen position still applies until the launcher unmounts.
    }
  }

  function closeNotice(restoreFocus = false) {
    if (restoreFocus) trigger.current?.focus();
    setNoticeOpen(false);
    setSkipIntro(false);
  }

  function showNotice() {
    setNoticeBelow((trigger.current?.getBoundingClientRect().top ?? 0) < 180);
    setNoticeOpen(true);
  }

  function confirmIntro() {
    if (skipIntro) {
      setIntroDismissed(true);
      try {
        window.localStorage.setItem(introStorageKey, 'true');
      } catch {
        // The preference still applies while this launcher is mounted.
      }
    }
    closeNotice(true);
  }

  return (
    <>
      <div
        className={`${positionClass} z-30`}
        style={positionStyle}
        onMouseEnter={showNotice}
        onMouseLeave={() => closeNotice()}
        onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget)) closeNotice();
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && visible) {
            event.stopPropagation();
            closeNotice(true);
          }
        }}
      >
        {dragPosition && (
          <>
            <div
              aria-hidden="true"
              className="pointer-events-none fixed inset-y-4 right-[74px] w-[123px] rounded-2xl border-2 border-dashed border-(--ds-brand) bg-(--ds-brand)/20 max-[800px]:right-1 max-[800px]:w-[94px]"
            >
              <div
                className="fixed right-[100px] size-[70px] rounded-full border border-dashed border-(--ds-guideText) bg-(--ds-guideText)/40 max-[800px]:right-4"
                style={{ bottom: dragPosition.start }}
              />
            </div>
            <p
              role="status"
              className="pointer-events-none absolute top-1/2 right-[calc(100%+46px)] m-0 w-max max-w-[calc(100vw-150px)] -translate-y-1/2 rounded-xl bg-(--ds-guideBg) px-6 py-3 text-[13px] leading-[1.5] text-(--ds-guideText) shadow-(--ds-guideShadow) max-[800px]:right-[calc(100%+24px)] max-[800px]:px-3"
            >
              놓으면 오른쪽 가장자리에 붙어요
            </p>
          </>
        )}
        <button
          ref={trigger}
          type="button"
          aria-label="AI 도우미 열기"
          aria-haspopup="dialog"
          aria-expanded={chatOpen}
          aria-describedby={visible ? noticeId : undefined}
          onFocus={(event) => {
            if (event.currentTarget.matches(':focus-visible')) showNotice();
          }}
          onPointerDown={startDrag}
          onPointerMove={moveDrag}
          onPointerUp={(event) => finishDrag(event, true)}
          onPointerCancel={(event) => finishDrag(event, false)}
          onLostPointerCapture={(event) => finishDrag(event, false)}
          onDragStart={(event) => event.preventDefault()}
          onClick={(event) => {
            if (suppressClick.current && event.detail !== 0) return;
            closeNotice();
            onOpen();
          }}
          className={`${buttonClass} touch-none select-none active:cursor-grabbing`}
        >
          <span className="pointer-events-none relative h-[46px] w-[50px] -scale-x-100 overflow-hidden rounded-full">
            <img
              src={dragPosition ? dragCharacter : aiCharacter}
              alt=""
              draggable={false}
              className="absolute top-[-32.78%] left-[-41.06%] h-[213.78%] w-[180.99%] max-w-none"
            />
          </span>
        </button>
        {visible &&
          (introDismissed ? (
            <div className="absolute top-1/2 right-full -translate-y-1/2 pr-2">
              <div
                id={noticeId}
                role="tooltip"
                className="relative grid gap-1 rounded-lg bg-(--ds-guideBg) px-4 py-2 text-xs leading-4 whitespace-nowrap text-(--ds-guideText) shadow-(--ds-guideShadow)"
              >
                <p className="m-0 flex gap-2">
                  <strong className="font-(family-name:--ds-font-heading) font-extrabold text-(--ds-link)">클릭</strong>
                  Chatbot 열기
                </p>
                <p className="m-0 flex gap-2">
                  <strong className="font-(family-name:--ds-font-heading) font-extrabold text-(--ds-link)">끌기</strong>
                  위치 옮기기
                </p>
                <img
                  src={hintTail}
                  alt=""
                  className="pointer-events-none absolute top-1/2 left-full max-w-none -translate-1/2 [transform:rotate(-90deg)_scale(.55,-.42)]"
                />
              </div>
            </div>
          ) : (
            <div className={`absolute right-0 ${noticeBelow ? 'top-full pt-2' : 'bottom-full pb-2'}`}>
              <div className="relative grid w-[300px] max-w-[calc(100vw-32px)] gap-2 rounded-lg bg-(--ds-guideBg) px-4 py-5 text-(--ds-guideText) shadow-(--ds-guideShadow)">
                <p className="m-0 flex items-center gap-1.5 font-(family-name:--ds-font-heading) text-[15px] leading-[1.5] font-extrabold">
                  <span className="grid size-4 place-content-center">
                    <img src={moveIcon} alt="" className="max-w-none scale-[.67]" />
                  </span>
                  이 버튼은 옮길 수 있어요
                </p>
                <p id={noticeId} className="m-0 text-[11px] leading-[1.5] font-semibold">
                  버튼이 화면을 가리면 끌어서 원하는 곳에 놓으세요.
                  <br />
                  옮긴 위치는 다음에 들어와도 그대로예요.
                </p>
                <div className="flex items-center justify-between gap-2">
                  <label className="flex cursor-pointer items-center gap-1.5 text-[11px]">
                    <input
                      type="checkbox"
                      className="m-0 size-3 accent-(--ds-brand)"
                      checked={skipIntro}
                      onChange={(event) => setSkipIntro(event.currentTarget.checked)}
                    />
                    다시 보지 않기
                  </label>
                  <button
                    type="button"
                    onClick={confirmIntro}
                    className="grid h-[30px] place-items-center rounded-sm border-0 bg-(--ds-primary) px-3 text-(--ds-primaryText) focus-visible:outline-2! focus-visible:outline-offset-2! focus-visible:outline-(--ds-focus)!"
                  >
                    <span className="text-[12px] font-extrabold">확인</span>
                  </button>
                </div>
                <img
                  src={introTail}
                  alt=""
                  className={`pointer-events-none absolute right-[35px] max-w-none translate-x-1/2 ${noticeBelow ? 'bottom-full translate-y-1/2 [transform:scale(.38,.3)]' : 'top-full -translate-y-1/2 [transform:scale(.38,-.3)]'}`}
                />
              </div>
            </div>
          ))}
      </div>
      {chatOpen &&
        renderChat(
          <div data-ai-chat-anchor className={positionClass + ' max-sm:invisible'} style={positionStyle}>
            <button type="button" className={buttonClass} aria-label="AI 도우미 닫기" onClick={onClose}>
              <img src={closeIcon} alt="" />
            </button>
          </div>,
        )}
    </>
  );
}
