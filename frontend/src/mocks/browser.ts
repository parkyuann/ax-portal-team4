import { setupWorker } from 'msw/browser';
import { auditLogHandler } from './auditLogHandler.ts';

import { apiClientHandlers } from './apiClientHandler.ts';

import { settingsExportHandler } from './settingsExportHandler.ts';

import { templateHandlers } from './templateHandlers.ts';

import { courseImportHandlers } from './courseImportHandlers.ts';

import { assigneeHandlers } from './assigneeHandlers.ts';
import { mockAssigneeBusinessId, mockAuditRequested } from './config.ts';
import { paths } from '../features/auth/authApi.ts';

const worker = setupWorker(
  ...(mockAuditRequested ? [auditLogHandler(), ...apiClientHandlers, settingsExportHandler, ...templateHandlers, ...courseImportHandlers] : []),
  ...(mockAssigneeBusinessId ? assigneeHandlers(paths.api, mockAssigneeBusinessId) : []),
);

export function startMocks() {
  return worker.start({
    quiet: true, // 발급 응답과 Bearer 요청을 MSW 콘솔에 남기지 않는다.
    onUnhandledFrame: 'bypass',
    serviceWorker: { url: import.meta.env.BASE_URL + 'mockServiceWorker.js' },
  });
}
