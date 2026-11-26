import { Component, lazy, type ComponentType, type ErrorInfo, type ReactNode } from 'react';
import { Button, Spin } from 'antd';
import { ChunkLoadError, loadChunk } from './chunkLoad.ts';

export { preload } from './chunkLoad.ts';

/** 이름 있는 export를 React.lazy로 감싼다. 같은 load 함수를 미리 받기(preload)에도 쓴다. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function lazyNamed<M extends Record<K, ComponentType<any>>, K extends keyof M>(load: () => Promise<M>, name: K) {
  return lazy(() => loadChunk(load)().then((module) => ({ default: module[name] })));
}

export function ScreenLoading({
  fullPage = false,
  label = '화면을 불러오고 있어요.',
}: {
  fullPage?: boolean;
  label?: string;
}) {
  return (
    <div
      className={`flex flex-col items-center justify-center gap-4 text-sm opacity-80 ${fullPage ? 'min-h-screen' : 'min-h-[320px]'}`}
      role="status"
      aria-live="polite"
    >
      <Spin size={fullPage ? 'large' : 'medium'} />
      <p>{label}</p>
    </div>
  );
}

/** resetKey가 바뀌면(다른 메뉴로 이동) 오류 상태를 지운다. 하위 화면은 다시 마운트하지 않는다. */
type BoundaryProps = { children: ReactNode; fullPage?: boolean; resetKey?: string };

/** 지연 로딩 화면의 청크 로드 실패·렌더 오류를 화면 단위로 막아 전체가 빈 화면이 되지 않게 한다. */
export class ScreenErrorBoundary extends Component<BoundaryProps, { error: Error | null }> {
  state = { error: null as Error | null };
  static getDerivedStateFromError(error: Error) {
    return { error };
  }
  componentDidUpdate(previous: BoundaryProps) {
    if (this.state.error && previous.resetKey !== this.props.resetKey) this.setState({ error: null });
  }
  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error(error, info.componentStack);
  }
  render() {
    const { error } = this.state;
    if (!error) return this.props.children;
    const chunk = error instanceof ChunkLoadError;
    return (
      <div
        className={`flex flex-col items-center justify-center gap-3 px-6 text-center ${this.props.fullPage ? 'min-h-screen' : 'min-h-[320px]'}`}
        role="alert"
      >
        <p className="text-base font-semibold">
          {chunk ? '화면을 불러오지 못했습니다.' : '화면을 표시하는 중 문제가 발생했습니다.'}
        </p>
        <p className="text-sm opacity-80">
          {chunk
            ? '네트워크 연결을 확인하거나 새 버전이 배포되었을 수 있습니다. 새로고침해 주세요.'
            : '새로고침한 뒤에도 계속되면 운영 담당자에게 문의해 주세요.'}
        </p>
        <Button type="primary" onClick={() => location.reload()}>
          새로고침
        </Button>
      </div>
    );
  }
}
