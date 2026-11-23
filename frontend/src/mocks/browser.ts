import { setupWorker } from 'msw/browser';
import { auditLogHandler } from './auditLogHandler.ts';

import { apiClientHandler } from './apiClientHandler.ts';

import { settingsExportHandler } from './settingsExportHandler.ts';

import { templateHandlers } from './templateHandlers.ts';

import { courseImportHandlers } from './courseImportHandlers.ts';

const worker = setupWorker(auditLogHandler(), apiClientHandler, settingsExportHandler, ...templateHandlers, ...courseImportHandlers);

export function startMocks() {
  return worker.start({
    onUnhandledFrame: 'bypass',
    serviceWorker: { url: import.meta.env.BASE_URL + 'mockServiceWorker.js' },
  });
}
