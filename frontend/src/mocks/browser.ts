import { setupWorker } from 'msw/browser';
import { auditLogHandler } from './auditLogHandler.ts';

import { apiClientHandler } from './apiClientHandler.ts';

import { settingsExportHandler } from './settingsExportHandler.ts';

import { templateHandlers } from './templateHandlers.ts';

import { courseImportHandlers } from './courseImportHandlers.ts';

import { assigneeHandlers } from './assigneeHandlers.ts';
import { mockAssigneeBusinessId, mockAuditRequested } from './config.ts';
import { paths } from '../features/auth/authApi.ts';

const worker = setupWorker(
  ...(mockAuditRequested ? [auditLogHandler(), apiClientHandler, settingsExportHandler, ...templateHandlers, ...courseImportHandlers] : []),
  ...(mockAssigneeBusinessId ? assigneeHandlers(paths.api, mockAssigneeBusinessId) : []),
);

export function startMocks() {
  return worker.start({
    onUnhandledFrame: 'bypass',
    serviceWorker: { url: import.meta.env.BASE_URL + 'mockServiceWorker.js' },
  });
}
