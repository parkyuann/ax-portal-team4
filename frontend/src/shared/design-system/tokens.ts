// Figma 6:3365 — final light and dark semantic colors.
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

const sharedColors = {
  brandHover: '#E55500',
  guideShadow: '0 5px 16px #7C889C0D',
  scrim: 'rgba(0, 0, 0, 0.2)',
  documentBg: '#FFFFFF',
  documentText: '#24272E',
  documentMuted: '#657084',
  documentBorder: '#3A3F4B',
};

export const palettes = {
  light: {
    ...sharedColors,
    page: foundations.brand.white,
    workspace: foundations.brand.white,
    surface: foundations.brand.white,
    subtle: '#F3F4F6',
    overlay: '#FFFFFF',
    overlayText: foundations.brand.black,
    text: '#1C1C1C',
    secondary: '#657084',
    muted: '#828895',
    disabled: '#ADB2BC',
    border: '#E0E3E8',
    brand: foundations.brand.orange,
    brandTint: '#FFF4E8',
    brandTintOnSurface: '#FFF4E8',
    brandTintOnPage: '#FFF4E8',
    navRail: foundations.brand.orange,
    navRailActive: '#FF7928',
    navRailText: foundations.brand.white,
    primary: foundations.brand.orange,
    primaryText: '#FFFFFF',
    link: '#B84300',
    progress: foundations.brand.orange,
    focus: '#2453B3',
    rowSelected: '#F3F4F6',
    chartAccent: foundations.brand.orange,
    track: '#ECEEF2',
    info: '#2453B3',
    infoBg: '#EFF6FF',
    roleBadge: '#3865B0',
    roleBadgeBg: '#EEF4FF',
    success: '#16765F',
    successBg: '#EDF8F4',
    warning: '#956A12',
    warningBg: '#FFFBEB',
    danger: '#D94D4D',
    dangerBg: '#FFF0F0',
    neutral: '#657084',
    neutralBg: '#F3F4F6',
    deadlineText: '#896D00',
    deadlineBg: '#FFFADB',
    askNoAnswerBg: '#BD3434',
    guideBg: '#3A3F4B',
    guideText: foundations.brand.white,
    primaryHover: '#C44700',
    primaryActive: '#A63A00',
    shadow: '0 4px 12px rgba(24, 32, 45, 0.04)',
    overlayShadow: '0 8px 24px rgba(24, 32, 45, 0.12), 0 2px 6px rgba(24, 32, 45, 0.06)',
  },
  dark: {
    ...sharedColors,
    page: '#181A20',
    workspace: '#181A20',
    surface: '#24272F',
    subtle: '#181A20',
    overlay: '#24272F',
    overlayText: foundations.brand.white,
    text: foundations.brand.white,
    secondary: '#828895',
    muted: '#828895',
    disabled: '#657084',
    border: '#3A3F4B',
    brand: foundations.brand.orange,
    brandTint: '#FF600033',
    brandTintOnSurface: '#503226',
    brandTintOnPage: '#46281A',
    navRail: foundations.brand.orange,
    navRailActive: '#FF7928',
    navRailText: foundations.brand.white,
    primary: foundations.brand.orange,
    primaryText: '#FFFFFF',
    link: foundations.brand.orange,
    progress: foundations.brand.orange,
    focus: '#B6D5FF',
    rowSelected: '#3A3F4B',
    chartAccent: foundations.brand.orange,
    track: '#3A3F4B',
    info: '#B6D5FF',
    infoBg: '#4E8CFF33',
    roleBadge: '#B6D5FF',
    roleBadgeBg: '#4E8CFF33',
    success: '#65E6B9',
    successBg: '#00FFA233',
    warning: '#F5D765',
    warningBg: '#30251F',
    danger: '#FF9999',
    dangerBg: '#FF1C1C33',
    neutral: '#ADB2BC',
    neutralBg: '#3A3F4B',
    deadlineText: '#FFD11C',
    deadlineBg: 'rgba(255, 250, 219, 0.3)',
    askNoAnswerBg: '#FF9999',
    guideBg: '#3A3F4B',
    guideText: foundations.brand.white,
    primaryHover: foundations.brand.orange,
    primaryActive: foundations.brand.orange,
    shadow: 'none',
    overlayShadow: '0 16px 40px rgba(0, 0, 0, 0.55), 0 0 0 1px #3A3F4B',
  },
};

export const tones = ['info', 'success', 'warning', 'danger', 'neutral', 'progress'] as const;
export function getPalette(mode: 'light' | 'dark') {
  if (!Object.hasOwn(palettes, mode)) throw new Error(`지원하지 않는 색상 모드: ${mode}`);
  return palettes[mode];
}

export function createCssVariables(mode: 'light' | 'dark') {
  const palette = getPalette(mode);
  const variables: Record<string, string | number> = Object.fromEntries(
    Object.entries(palette).map(([key, value]) => [`--ds-${key}`, value]),
  );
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
