// Figma 1:1681, 2026-11-02 확인. 재구성 제안값과 브랜드 기준의 차이는 docs/design-system.md 참고.
export const foundations = {
  brand: { orange: '#FF6000', white: '#F9F9F9', black: '#1C1C1C', grey: '#F2EDE6', yellow: '#FFE066' },
  font: {
    body: 'Pretendard, "Noto Sans KR", "Malgun Gothic", system-ui, sans-serif',
    heading: 'SUITE, Pretendard, "Noto Sans KR", "Malgun Gothic", system-ui, sans-serif',
    latin: 'Montserrat, Arial, sans-serif',
  },
  typography: {
    metric: { size: 56, lineHeight: 68, weight: 700 },
    display: { size: 40, lineHeight: 52, weight: 700 },
    heading: { size: 28, lineHeight: 40, weight: 700 },
    title: { size: 18, lineHeight: 28, weight: 700 },
    body: { size: 14, lineHeight: 22, weight: 400 },
    caption: { size: 12, lineHeight: 18, weight: 400 },
  },
  space: { 1: 4, 2: 8, 3: 12, 4: 16, 6: 24, 8: 32, 10: 40, 12: 48 },
  radius: { control: 12, card: 16, auth: 20, pill: 999 },
  control: { small: 32, compact: 36, default: 40, large: 48 },
  icon: { small: 16, default: 18, large: 24 },
  layout: { header: 64, rail: 76, content: 1440, compactBreakpoint: 800 },
};

const guide = {
  guideBg: '#3A3F4B',
  guideText: foundations.brand.white,
  guideShadow: '0 5px 16px #7C889C0D',
};

export const palettes = {
  light: {
    ...guide,
    workspace: '#F9F9F9', brandTint: '#FFF4E8', muted: '#828895', deadlineText: foundations.brand.orange, deadlineBg: '#FFFADB', brand: foundations.brand.orange, chartAccent: foundations.brand.orange,
    page: '#F9F9F9', surface: '#F9F9F9', subtle: '#F3F4F6', overlay: '#FFFFFF',
    text: '#24272E', secondary: '#657084', disabled: '#ADB2BC', border: '#E0E3E8',
    primaryBg: '#FFF4E8', primary: '#B84000', primaryHover: '#C44700', primaryActive: '#A63A00', primaryText: '#FFFFFF',
    link: foundations.brand.orange, focus: '#2453B3', track: '#ECEEF2',
    info: '#2453B3', infoBg: '#EFF6FF', success: '#06785F', successBg: '#ECFDF5',
    warning: '#956A12', warningBg: '#FFFBEB', danger: '#BD3434', dangerBg: '#FFF0F0',
    shadow: '0 4px 12px rgba(24, 32, 45, 0.04)',
  },
  dark: {
    ...guide,
    workspace: '#181A20', brandTint: 'rgba(255,96,0,0.2)', muted: '#828895', deadlineText: foundations.brand.orange, deadlineBg: 'rgba(255,224,102,0.2)', brand: foundations.brand.orange, chartAccent: foundations.brand.orange,
    page: '#1C1C1C', surface: '#24272F', subtle: '#181A20', overlay: '#24272F',
    text: '#F3F4F7', secondary: '#B0C4E3', disabled: '#6B717C', border: '#3A3F4B',
    primaryBg: '#30251F', primary: '#B84000', primaryHover: '#C44700', primaryActive: '#A63A00', primaryText: '#FFFFFF',
    link: '#FF914D', focus: '#B6D5FF', track: '#3A3F4B',
    info: '#B6D5FF', infoBg: '#20273D', success: '#65E6B9', successBg: '#193B32',
    warning: '#F5D765', warningBg: '#30251F', danger: '#FF9999', dangerBg: '#3D2528',
    shadow: 'none',
  },
};

export const tones = ['info', 'success', 'warning', 'danger'];
export function getPalette(mode: 'light' | 'dark') {
  if (!Object.hasOwn(palettes, mode)) throw new Error(`지원하지 않는 색상 모드: ${mode}`);
  return palettes[mode];
}

export function createCssVariables(mode: 'light' | 'dark') {
  const palette = getPalette(mode);
  const variables: Record<string, string | number> = Object.fromEntries(Object.entries(palette).map(([key, value]) => [`--ds-${key}`, value]));
  for (const [key, value] of Object.entries(foundations.space)) variables[`--ds-space-${key}`] = `${value}px`;
  for (const [key, value] of Object.entries(foundations.radius)) variables[`--ds-radius-${key}`] = `${value}px`;
  for (const [key, value] of Object.entries(foundations.font)) variables[`--ds-font-${key}`] = value;
  for (const [key, value] of Object.entries(foundations.typography)) {
    variables[`--ds-type-${key}-size`] = `${value.size}px`;
    variables[`--ds-type-${key}-line`] = `${value.lineHeight}px`;
    variables[`--ds-type-${key}-weight`] = value.weight;
  }
  variables['--ds-content-width'] = `${foundations.layout.content}px`;
  variables['--ds-header-height'] = `${foundations.layout.header}px`;
  return variables;
}


