import type { Template } from '../templateVersions.ts';
import { seedConfiguration } from './configurationSeeds.ts';
import type { Configuration } from './configurationSeeds.ts';
import { seedHolidays } from './holidayMock.ts';
export type ConfigurationStorage = Pick<Storage, 'getItem' | 'setItem'>;
export const configurationKey = 'itlab.configuration-preview.v1';
export const businessIds = ['business-1', 'business-2'];
export function readConfiguration(storage?: ConfigurationStorage): Configuration {
  const saved = storage?.getItem(configurationKey);
  if (saved) {
    const value = JSON.parse(saved) as Configuration;
    if (
      !value ||
      !Number.isSafeInteger(value.revision) ||
      !value.templates ||
      !value.lists ||
      !Array.isArray(value.settings) ||
      !value.intents ||
      !value.qa ||
      !Array.isArray(value.applied)
    )
      throw new Error('설정 저장소를 읽지 못했습니다.');
    return value;
  }
  const initial = seedConfiguration(structuredClone(seedHolidays));
  for (const id of businessIds) {
    const legacy = storage?.getItem('itlab.template-preview.v1.' + id);
    if (legacy) initial.templates[id] = JSON.parse(legacy);
  }
  const holidays = storage?.getItem('ax-preview-holidays-v1');
  if (holidays) initial.settings = JSON.parse(holidays);
  return initial;
}
export function writeConfiguration(storage: ConfigurationStorage, next: Configuration) {
  storage.setItem(configurationKey, JSON.stringify({ ...next, revision: next.revision + 1 }));
}
export function readConfigurationTemplates(storage: ConfigurationStorage, businessId: string) {
  return readConfiguration(storage).templates[businessId] ?? [];
}
export function writeConfigurationTemplates(storage: ConfigurationStorage, businessId: string, rows: Template[]) {
  const state = readConfiguration(storage);
  state.templates[businessId] = rows;
  writeConfiguration(storage, state);
}
