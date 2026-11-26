import type { Template } from '../templateVersions.ts';
import type { Holiday } from './holidayMock.ts';
export type Lookup = { key: string; type: 'business' | 'area' | 'organization'; name: string };
export type Intent = { key: string; name: string; examples: string[] };
export type Qa = { key: string; intentKey: string; question: string; answer: string };
export type Configuration = {
  revision: number;
  templates: Record<string, Template[]>;
  lists: Record<string, Lookup[]>;
  settings: Holiday[];
  intents: Record<string, Intent[]>;
  qa: Record<string, Qa[]>;
  applied: string[];
};
export const templateSeed: Template = {
  id: 'template-1',
  key: 'TPL-001',
  name: '예시 할 일 1',
  stage: '단계 1',
  areaId: 'area-1',
  base: 'START',
  offset: 0,
  needsReview: false,
  active: true,
  version: 1,
};
export function seedConfiguration(settings: Holiday[]): Configuration {
  const lists = (id: string): Lookup[] => [
    { key: id, type: 'business', name: id === 'business-1' ? '사업 1' : '사업 2' },
    ...[1, 2].flatMap<Lookup>((n) => [
      { key: `area-${n}`, type: 'area', name: `영역 ${n}` },
      { key: `org-${n}`, type: 'organization', name: `조직 단위 ${n}` },
    ]),
  ];
  return {
    revision: 0,
    templates: { 'business-1': [structuredClone(templateSeed)], 'business-2': [] },
    lists: { 'business-1': lists('business-1'), 'business-2': lists('business-2') },
    settings,
    intents: {
      'business-1': [{ key: 'intent-1', name: '업무 안내', examples: ['업무 안내는 어디에서 확인하나요?'] }],
      'business-2': [],
    },
    qa: {
      'business-1': [
        {
          key: 'qa-1',
          intentKey: 'intent-1',
          question: '업무 안내는 어디에서 확인하나요?',
          answer: '안내 문서를 확인해 주세요.',
        },
      ],
      'business-2': [],
    },
    applied: [],
  };
}
