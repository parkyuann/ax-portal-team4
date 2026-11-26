// 서버 ShiftReason 코드(마감 당김 사유) → 화면 문구. 명세 F05 "원래 날짜와 사유 표시".
const shiftReasonLabels: Record<string, string> = {
  PUBLIC_HOLIDAY: '공휴일',
  SATURDAY: '토요일',
  SUNDAY: '일요일',
  COMPANY_HOLIDAY: '회사 휴무일',
};

/** 당김 사유 코드를 한국어로 바꿔 ' · '로 잇습니다. 모르는 코드는 영어 그대로 보이지 않게 '휴무일'로 표시합니다. */
export function shiftReasonLabel(codes: readonly string[] | null | undefined) {
  return [...new Set((codes ?? []).map((code) => shiftReasonLabels[code] ?? '휴무일'))].join(' · ');
}
