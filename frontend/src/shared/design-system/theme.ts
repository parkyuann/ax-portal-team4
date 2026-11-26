import { foundations, getPalette } from './tokens.ts';

export function createThemeTokens(mode: 'light' | 'dark') {
  const p = getPalette(mode);
  return {
    colorPrimary: p.primary, colorPrimaryHover: p.primaryHover, colorPrimaryActive: p.primaryActive,
    colorInfo: p.info, colorSuccess: p.success, colorWarning: p.warning, colorError: p.danger,
    colorLink: p.link, colorLinkHover: p.link, colorLinkActive: p.link,
    colorText: p.text, colorTextHeading: p.text, colorTextSecondary: p.secondary,
    colorTextDescription: p.secondary, colorTextDisabled: p.disabled,
    colorTextLightSolid: p.primaryText,
    colorBgBase: p.page, colorBgLayout: p.page, colorBgContainer: p.surface,
    colorBgElevated: p.overlay, colorFillAlter: p.subtle, colorBgContainerDisabled: p.subtle,
    colorBorder: p.border, colorBorderSecondary: p.border, colorPrimaryBorder: p.primary, colorBgMask: p.scrim,
    colorErrorBg: p.dangerBg, colorSuccessBg: p.successBg, colorInfoBg: p.infoBg, colorWarningBg: p.warningBg,
    fontFamily: foundations.font.body, fontSize: 14, fontSizeSM: 12,
    fontSizeHeading1: 40, fontSizeHeading2: 28, fontSizeHeading3: 18,
    lineHeight: 22 / 14, borderRadius: foundations.radius.control, borderRadiusLG: foundations.radius.card,
    controlHeight: foundations.control.default, controlHeightSM: foundations.control.small,
    controlHeightLG: foundations.control.large,
    controlOutline: p.focus, controlOutlineWidth: 2, boxShadowSecondary: p.shadow,
  };
}

export function createComponentTokens(mode: 'light' | 'dark') {
  const p = getPalette(mode);
  return {
    Button: { primaryColor: p.primaryText, solidTextColor: p.primaryText, primaryShadow: 'none',
      defaultBg: p.surface, defaultColor: p.text, defaultBorderColor: p.border,
      defaultHoverColor: p.link, defaultHoverBorderColor: p.brand, defaultHoverBg: p.subtle,
      fontWeight: 600 },
    Card: { borderRadiusLG: foundations.radius.card, bodyPadding: 24, headerFontSize: 18 },
    Input: { activeBorderColor: p.focus, hoverBorderColor: p.brand, activeShadow: `0 0 0 2px ${p.infoBg}` },
    DatePicker: { cellWidth: 40, cellHeight: 28, textHeight: 40 },
    Select: { activeBorderColor: p.focus, hoverBorderColor: p.brand, optionSelectedBg: p.rowSelected },
    Progress: { defaultColor: p.chartAccent, remainingColor: p.track },
    Pagination: { colorPrimary: p.brand, colorPrimaryHover: p.brand, itemActiveColor: p.text, itemActiveColorHover: p.text, itemActiveBg: p.rowSelected },
    Modal: { borderRadiusLG: foundations.radius.card, contentBg: p.overlay, headerBg: p.overlay },
    Table: { rowSelectedBg: p.rowSelected, rowSelectedHoverBg: p.rowSelected },
    Tag: { borderRadiusSM: foundations.radius.pill },
    Typography: { titleMarginTop: 0, titleMarginBottom: 16 },
    Alert: { borderRadiusLG: foundations.radius.control },
    Tabs: { itemColor: p.secondary, itemSelectedColor: p.text, itemHoverColor: p.link, itemActiveColor: p.text, inkBarColor: p.brand },
  };
}
