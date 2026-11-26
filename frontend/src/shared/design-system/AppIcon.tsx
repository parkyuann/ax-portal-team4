import bookLight from './assets/book-light.svg';
import bookDark from './assets/book-dark.svg';
import externalLight from './assets/external-light.svg';
import externalDark from './assets/external-dark.svg';
import warningLight from './assets/warning-light.svg';
import warningDark from './assets/warning-dark.svg';
import { useDesignSystem } from './DesignSystemProvider.tsx';

// Figma 원본 SVG의 내재 크기를 유지한다. 업무별 아이콘은 실제 사용 시 추가한다.
export const iconNames = ['book', 'external', 'warning'] as const;
const icons = {
  book: { light: bookLight, dark: bookDark },
  external: { light: externalLight, dark: externalDark },
  warning: { light: warningLight, dark: warningDark },
};
export function AppIcon({ name, label }: { name: keyof typeof icons; label?: string }) {
  const { resolvedMode } = useDesignSystem();
  if (!icons[name]) throw new Error(`등록되지 않은 아이콘: ${name}`);
  return (
    <img className="ds-icon" src={icons[name][resolvedMode]} alt={label || ''} aria-hidden={label ? undefined : true} />
  );
}
