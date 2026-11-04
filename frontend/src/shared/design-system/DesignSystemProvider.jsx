import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { App as AntApp, ConfigProvider, theme } from 'antd';
import koKR from 'antd/locale/ko_KR';
import { createCssVariables } from './tokens.js';
import { createComponentTokens, createThemeTokens } from './theme.js';
import './design-system.css';

const ThemeContext = createContext(null);
const storageKey = 'lion-time.color-mode';
const validModes = ['system', 'light', 'dark'];
function savedMode() {
  try {
    const value = localStorage.getItem(storageKey);
    return validModes.includes(value) ? value : 'system';
  } catch { return 'system'; }
}
function systemDark() {
  return typeof matchMedia === 'function' && matchMedia('(prefers-color-scheme: dark)').matches;
}

export function DesignSystemProvider({ children }) {
  const [mode, setModeState] = useState(savedMode);
  const [dark, setDark] = useState(systemDark);
  const root = useRef(null);
  const resolvedMode = mode === 'system' ? dark ? 'dark' : 'light' : mode;
  useEffect(() => {
    const query = matchMedia('(prefers-color-scheme: dark)');
    const onChange = (event) => setDark(event.matches);
    query.addEventListener('change', onChange);
    const onStorage = (event) => {
      if (event.key === storageKey) setModeState(validModes.includes(event.newValue) ? event.newValue : 'system');
    };
    addEventListener('storage', onStorage);
    return () => { query.removeEventListener('change', onChange); removeEventListener('storage', onStorage); };
  }, []);
  const value = useMemo(() => ({ mode, resolvedMode, getContainer: () => root.current,
    setMode(next) {
      if (!validModes.includes(next)) throw new Error('지원하지 않는 테마 설정입니다.');
      setModeState(next);
      try { localStorage.setItem(storageKey, next); } catch { /* 저장 불가 환경에서도 현재 화면에는 반영 */ }
    },
  }), [mode, resolvedMode]);
  const config = useMemo(() => {
    const tokens = createThemeTokens(resolvedMode);
    const algorithm = resolvedMode === 'dark' ? theme.darkAlgorithm : theme.defaultAlgorithm;
    return {
      // 파생 팔레트는 Ant Design에 맡기고, Figma의 명시적 의미색은 마지막에 유지한다.
      algorithm: (seed, map) => ({ ...algorithm(seed, map), ...tokens }),
      token: tokens, components: createComponentTokens(resolvedMode),
    };
  }, [resolvedMode]);
  return <ThemeContext.Provider value={value}>
    <div ref={root} className="ds-root" data-theme={resolvedMode} style={createCssVariables(resolvedMode)}>
      <ConfigProvider locale={koKR} theme={config} getPopupContainer={() => root.current ?? document.body}>
        <AntApp>{children}</AntApp>
      </ConfigProvider>
    </div>
  </ThemeContext.Provider>;
}

export function useDesignSystem() {
  const context = useContext(ThemeContext);
  if (!context) throw new Error('DesignSystemProvider 내부에서 사용하세요.');
  return context;
}
