import test from 'node:test';
import assert from 'node:assert/strict';
import { createCssVariables, foundations, getPalette, palettes, tones } from '../src/shared/design-system/tokens.ts';
import { createThemeTokens } from '../src/shared/design-system/theme.ts';

function luminance(hex) {
  const c = hex.slice(1).match(/../g).map((value) => parseInt(value, 16) / 255).map((value) => value <= .04045 ? value / 12.92 : ((value + .055) / 1.055) ** 2.4);
  return c[0] * .2126 + c[1] * .7152 + c[2] * .0722;
}
function contrast(a, b) {
  const values = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (values[0] + .05) / (values[1] + .05);
}

for (const mode of ['light', 'dark']) {
  test(`${mode}: 본문·보조 문구·주요 버튼·상태 레이블의 대비가 4.5:1 이상이다`, () => {
    const p = palettes[mode];
    for (const [name, fg, bg] of [['body', p.text, p.surface], ['secondary', p.secondary, p.page], ['primary', p.primaryText, p.primary], ['primaryHover', p.primaryText, p.primaryHover], ...tones.map((tone) => [tone, p[tone], p[`${tone}Bg`]])]) {
      assert.ok(contrast(fg, bg) >= 4.5, `${name}: ${contrast(fg, bg).toFixed(2)}:1`);
    }
  });
  test(`${mode}: 오늘 마감 색상은 브랜드 색상을 사용한다`, () => {
    const vars = createCssVariables(mode);
    assert.equal(vars['--ds-deadlineText'], foundations.brand.orange);
    if (mode === 'light') assert.equal(vars['--ds-link'], foundations.brand.orange);
    else assert.ok(contrast(palettes[mode].link, palettes[mode].surface) >= 4.5);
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
