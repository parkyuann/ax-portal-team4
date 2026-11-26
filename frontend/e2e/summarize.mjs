// Playwright JSON 결과를 30줄 이하로 요약한다. 사용: node e2e/summarize.mjs [결과 파일]
import { readFileSync } from 'node:fs';
import { stripVTControlCharacters } from 'node:util';

const file = process.argv[2] || 'e2e-results/results.json';
let report;
try {
  report = JSON.parse(readFileSync(file, 'utf8'));
} catch {
  console.log(`결과 파일 없음: ${file} (npm run test:e2e 먼저 실행)`);
  process.exit(1);
}

const failures = [];
const walk = (suite, titles = []) => {
  const path = suite.title ? [...titles, suite.title] : titles;
  for (const spec of suite.specs ?? []) {
    for (const t of spec.tests ?? []) {
      const result = t.results?.at(-1);
      if (t.status === 'unexpected' || t.status === 'flaky') {
        const message =
          stripVTControlCharacters(result?.error?.message ?? '')
            .split('\n')
            .find(Boolean) ?? '';
        const trace = result?.attachments?.find((a) => a.name === 'trace')?.path;
        failures.push({ title: [...path, spec.title].join(' › '), status: t.status, message, trace });
      }
    }
  }
  for (const child of suite.suites ?? []) walk(child, path);
};
for (const suite of report.suites ?? []) walk(suite);

const s = report.stats ?? {};
const globalErrors = (report.errors ?? []).map((e) => (e.message ?? '').split('\n').find(Boolean));
console.log(
  `통과 ${s.expected ?? 0} · 실패 ${s.unexpected ?? 0} · 불안정 ${s.flaky ?? 0} · 건너뜀 ${s.skipped ?? 0} · ${Math.round((s.duration ?? 0) / 1000)}초`,
);
for (const message of globalErrors.slice(0, 3)) console.log(`전체 오류: ${message}`);
for (const f of failures.slice(0, 8)) {
  console.log(`✗ ${f.title}`);
  if (f.message) console.log(`  ${f.message.slice(0, 200)}`);
  if (f.trace) console.log(`  trace: ${f.trace}`);
}
if (failures.length > 8) console.log(`… 실패 ${failures.length - 8}건 더 (e2e-results/report 참고)`);
process.exit(failures.length || globalErrors.length ? 1 : 0);
