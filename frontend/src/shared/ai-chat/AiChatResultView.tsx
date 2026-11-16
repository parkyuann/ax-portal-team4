export type AiSource = { title: string; location: string; excerpt: string; url?: string };
export type AiChatResult =
  | { kind: 'answer'; title: string; body: string; sources: AiSource[] }
  | { kind: 'no-answer'; message: string; suggestions: string[] }
  | { kind: 'privacy' }
  | { kind: 'error'; message: string }
  | { kind: 'loading' };

export function AiChatResultView({ result, onSource, onSuggestion, onRetry, onCopy }: {
  result: AiChatResult; onSource: (source: AiSource) => void;
  onSuggestion: (question: string) => void; onRetry: () => void; onCopy: (text: string) => void;
}) {
  const button = 'rounded-md border border-solid border-(--ds-border) bg-(--ds-overlay) px-3 py-2 text-sm text-(--ds-text) focus-visible:outline-2 focus-visible:outline-(--ds-focus)';
  if (result.kind === 'loading') return <p role="status" className="p-6 text-sm">답변을 준비하고 있습니다…</p>;
  if (result.kind === 'answer') return <article className="flex flex-col gap-4 rounded-xl border border-solid border-[#ff6000] bg-(--ds-overlay) p-6">
    <h3 className="m-0 text-lg leading-[26px] font-bold">{result.title}</h3><p className="whitespace-pre-wrap text-sm leading-[22px]">{result.body}</p>
    {result.sources.map((source, i) => <div key={i} className="flex flex-col gap-2"><div className="border-0 border-l-2 border-solid border-(--ds-text) bg-(--ds-primaryBg) p-3"><p className="text-sm font-semibold">{source.title}</p><p className="text-xs text-(--ds-secondary)">{source.location}</p></div><button type="button" className={`${button} self-start`} onClick={() => onSource(source)}>출처 보기</button></div>)}
    <button type="button" className={`${button} self-start`} onClick={() => onCopy(`${result.title}\n${result.body}`)}>답변 복사</button>
  </article>;
  const privacy = result.kind === 'privacy';
  return <div className="flex flex-col gap-4"><section role="status" className="flex flex-col gap-4 rounded-xl border border-solid border-(--ds-danger) bg-(--ds-dangerBg) p-6">
    <p className="text-xs font-bold text-(--ds-danger)">{privacy ? '개인정보 감지 · 전송 전 차단' : result.kind === 'no-answer' ? '확신도 낮음 · 답변 불가' : '답변을 불러오지 못했습니다'}</p>
    <h3 className="m-0 text-lg font-bold">{privacy ? '개인정보를 지우고 다시 물어보세요.' : result.kind === 'no-answer' ? '현재 근거로는 답변하기 어려워요.' : '잠시 후 다시 시도해 주세요.'}</h3>
    <p className="text-sm leading-[22px]">{privacy ? '주민등록번호 등 민감한 정보는 보낼 수 없습니다. 업무 내용만 남긴 질문으로 수정해 주세요.' : result.message}</p>
    {privacy && <p className="text-xs text-(--ds-secondary)">이 문장은 전송·저장되지 않았습니다.</p>}
    {result.kind === 'error' && <button type="button" className={button} onClick={onRetry}>다시 시도</button>}
  </section>{result.kind === 'no-answer' && <div className="flex flex-col gap-2"><p className="text-sm font-bold">관련 질문으로 다시 물어보세요</p>{result.suggestions.map(text => <button type="button" key={text} className={`${button} text-left`} onClick={() => onSuggestion(text)}>{text}</button>)}</div>}</div>;
}
