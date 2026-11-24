export const mockAuditRequested = import.meta.env?.DEV === true && import.meta.env.VITE_MOCK_ADMIN_AUDIT === 'true';
export const mockAssigneeBusinessId = import.meta.env?.DEV === true ? import.meta.env.VITE_MOCK_ASSIGNEE_BUSINESS_ID?.trim() : undefined;
export let mockAssigneeEnabled = false;
export function markMockAssigneeReady() { mockAssigneeEnabled = true; }
export let mockAuditEnabled = false;

export function markMockAuditReady() {
  mockAuditEnabled = true;
}
