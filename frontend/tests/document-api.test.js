import test, { afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { documentExternalUrl } from '../src/features/documents/documentApi.ts';
import { documentApi } from '../src/features/documents/documentApi.ts';
const originalFetch = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = originalFetch;
});
const json = (data, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } });

test('document list encodes business/query and preserves server pagination', async () => {
  globalThis.fetch = async (url, options) => {
    const query = new URL(url, 'https://example.test').searchParams;
    assert.equal(query.get('businessId'), 'business/1');
    assert.equal(query.get('q'), '예시 & 문서');
    assert.equal(query.get('page'), '2');
    assert.equal(options.credentials, 'same-origin');
    return json({ items: [], page: 2, size: 6, totalElements: 6, totalPages: 1 });
  };
  assert.deepEqual((await documentApi.list('business/1', '예시 & 문서', 2)).items, []);
});

test('PDF fetch uses the authenticated document endpoint and returns binary bytes', async () => {
  globalThis.fetch = async (url, options) => {
    assert.equal(url, '/api/documents/document%2F1/file');
    assert.equal(options.credentials, 'same-origin');
    assert.equal(options.headers.get('Accept'), 'application/pdf');
    return new Response('%PDF-1.7\nexample', { headers: { 'Content-Type': 'application/pdf' } });
  };
  assert.ok((await (await documentApi.file('document/1')).text()).startsWith('%PDF-'));
});

test('PDF permission errors and invalid MIME never become successful files', async () => {
  globalThis.fetch = async () => json({ error: { code: 'FORBIDDEN' } }, 403);
  await assert.rejects(documentApi.file('id'), (error) => error.status === 403);
  globalThis.fetch = async () => new Response('<html>login</html>', { headers: { 'Content-Type': 'text/html' } });
  await assert.rejects(documentApi.file('id'), (error) => error.code === 'INVALID_RESPONSE');
});

test('external documents reject script/http/credentials and preserve safe HTTPS URLs', () => {
  for (const value of [
    'javascript:alert(1)',
    'http://example.com',
    'https://user:password@example.com',
    'data:text/html,a',
    null,
    'invalid',
  ])
    assert.equal(documentExternalUrl(value), null);
  assert.equal(documentExternalUrl('https://example.com/doc?q=1'), 'https://example.com/doc?q=1');
});
