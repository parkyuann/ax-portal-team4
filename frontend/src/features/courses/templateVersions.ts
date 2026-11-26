export const baseLabels = { START: '과정 시작일', END: '과정 종료일', CYCLE_END: '월 주기 종료일', ALWAYS: '상시' };
export type TemplateFields = {
  key: string;
  name: string;
  stage: string;
  areaId: string;
  base: keyof typeof baseLabels;
  offset: number;
  offsetLong?: number | null;
  offsetShort?: number | null;
  needsReview: boolean;
  active: boolean;
  tags?: string[];
  performer?: string;
  system?: string;
  documentId?: string;
};
export type TemplateRevision = TemplateFields & { id: string; version: number };
export type Template = TemplateRevision & { revisions?: TemplateRevision[] };

export function templateRevisions(template: Template): TemplateRevision[] {
  const { revisions, ...current } = template;
  return [...(revisions ?? []), current];
}

export function templateDraft(template: Template): TemplateRevision {
  const { revisions: _revisions, ...current } = template;
  return { ...current, version: current.version + 1, offset: current.offset - 2, needsReview: !current.needsReview };
}

const labels: Record<keyof TemplateFields, string> = {
  key: '템플릿 키',
  name: '할 일명',
  stage: '단계',
  areaId: '담당 영역',
  base: '기준일',
  offset: '기본 오프셋',
  offsetLong: '장기 과정 오프셋',
  offsetShort: '단기 과정 오프셋',
  needsReview: '리더 확인',
  active: '사용 상태',
  tags: '태그',
  performer: '수행자',
  system: '시스템',
  documentId: '참고 문서',
};
function display(key: keyof TemplateFields, value: unknown): string {
  if (key === 'base') return baseLabels[value as keyof typeof baseLabels];
  if (key === 'needsReview') return value ? '필요' : '선택 안 함';
  if (key === 'active') return value ? '사용 중' : '보관';
  if (key.startsWith('offset')) return value == null ? '기본값 사용' : `${value}일`;
  return Array.isArray(value) ? value.join(', ') || '—' : String(value ?? '—');
}
export function compareTemplates(before: TemplateRevision, after: TemplateRevision) {
  return (Object.keys(labels) as (keyof TemplateFields)[])
    .filter((key) => JSON.stringify(before[key] ?? null) !== JSON.stringify(after[key] ?? null))
    .map((key) => ({
      key,
      label: labels[key],
      before: display(key, before[key]),
      after: display(key, after[key]),
      kind:
        key === 'needsReview' ? '확인 변경' : key.startsWith('offset') || key === 'base' ? '기한 변경' : '내용 변경',
    }));
}
