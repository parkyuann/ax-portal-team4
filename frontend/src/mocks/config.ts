export const mockAuditRequested = import.meta.env?.DEV === true && import.meta.env.VITE_MOCK_ADMIN_AUDIT === 'true';
export let mockAuditEnabled = false;

export function markMockAuditReady() {
  mockAuditEnabled = true;
}
