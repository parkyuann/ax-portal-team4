import test from 'node:test';
import assert from 'node:assert/strict';
import { createCssVariables, foundations, getPalette, palettes } from '../src/shared/design-system/tokens.ts';
import { createThemeTokens } from '../src/shared/design-system/theme.ts';

// Figma 6:3365
const semanticColors = {
  page: ['#F9F9F9', '#181A20'],
  workspace: ['#F9F9F9', '#181A20'],
  surface: ['#F9F9F9', '#24272F'],
  subtle: ['#F3F4F6', '#181A20'],
  overlay: ['#FFFFFF', '#24272F'],
  text: ['#1C1C1C', '#F9F9F9'],
  secondary: ['#657084', '#828895'],
  muted: ['#828895', '#828895'],
  disabled: ['#ADB2BC', '#657084'],
  border: ['#E0E3E8', '#3A3F4B'],
  brand: ['#FF6000', '#FF6000'],
  brandTint: ['#FFF4E8', '#FF600033'],
  brandTintOnSurface: ['#FFF4E8', '#503226'],
  brandTintOnPage: ['#FFF4E8', '#46281A'],
  navRail: ['#FF6000', '#FF6000'],
  navRailActive: ['#FF7928', '#FF7928'],
  navRailText: ['#F9F9F9', '#F9F9F9'],
  primary: ['#FF6000', '#FF6000'],
  primaryText: ['#FFFFFF', '#FFFFFF'],
  link: ['#B84300', '#FF6000'],
  focus: ['#2453B3', '#B6D5FF'],
  rowSelected: ['#F3F4F6', '#3A3F4B'],
  chartAccent: ['#FF6000', '#FF6000'],
  track: ['#ECEEF2', '#3A3F4B'],
  info: ['#2453B3', '#B6D5FF'],
  infoBg: ['#EFF6FF', '#4E8CFF33'],
  success: ['#16765F', '#65E6B9'],
  successBg: ['#EDF8F4', '#00FFA233'],
  warning: ['#956A12', '#F5D765'],
  warningBg: ['#FFFBEB', '#30251F'],
  danger: ['#D94D4D', '#FF9999'],
  dangerBg: ['#FFF0F0', '#FF1C1C33'],
  neutral: ['#657084', '#ADB2BC'],
  neutralBg: ['#F3F4F6', '#3A3F4B'],
  deadlineText: ['#896D00', '#FFD11C'],
  deadlineBg: ['#FFFADB', 'rgba(255, 250, 219, 0.3)'],
  askNoAnswerBg: ['#BD3434', '#FF9999'],
  guideBg: ['#3A3F4B', '#3A3F4B'],
  guideText: ['#F9F9F9', '#F9F9F9'],
};

for (const [index, mode] of ['light', 'dark'].entries()) {
  test(`${mode}: 최종 Figma 시맨틱 컬러가 CSS 변수에 반영된다`, () => {
    const vars = createCssVariables(mode);
    for (const [role, values] of Object.entries(semanticColors)) {
      assert.equal(vars[`--ds-${role}`], values[index], role);
    }
  });
  test(`${mode}: Ant Design과 CSS 변수는 동일한 토큰 원본을 사용한다`, () => {
    const vars = createCssVariables(mode);
    const theme = createThemeTokens(mode);
    assert.equal(vars['--ds-primary'], theme.colorPrimary);
    assert.equal(vars['--ds-page'], theme.colorBgLayout);
    assert.equal(vars['--ds-text'], theme.colorText);
    assert.equal(vars['--ds-border'], theme.colorBorder);
    assert.equal(vars['--ds-radius-control'], `${theme.borderRadius}px`);
    assert.equal(vars['--ds-type-body-size'], `${theme.fontSize}px`);
  });
}
test('의미별 색상은 두 모드에서 같은 역할을 빠짐없이 제공한다', () => {
  assert.deepEqual(Object.keys(palettes.light).sort(), Object.keys(palettes.dark).sort());
  assert.throws(() => getPalette('invalid'), /지원하지 않는/);
});
test('간격은 4px 단위이고 접근 가능한 컨트롤 크기 순서를 유지한다', () => {
  assert.ok(Object.values(foundations.space).every((value) => value % 4 === 0));
  assert.ok(foundations.control.small < foundations.control.default);
  assert.ok(foundations.control.default < foundations.control.large);
});
