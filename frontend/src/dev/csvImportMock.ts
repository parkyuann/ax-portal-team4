const headers = ['external_key', 'business', 'name', 'start_date', 'end_date', 'capacity', 'length_type', 'org_unit', 'assignee_area1', 'assignee_area2'];
const existing = 'CLOUD-26-03,사업 1,과정 3,2026-09-01,2026-11-30,30,단기,조직 단위 1,user3@example.com,user2@example.com';
const sample = [
  'FE-26-04,사업 1,과정 4,2026-11-09,2027-02-05,30,단기,조직 단위 1,user1@example.com,user2@example.com',
  'BE-26-03,사업 1,과정 5,2026-11-16,2027-02-19,30,단기,조직 단위 1,user3@example.com,user4@example.com',
  existing.replace(/user2@/, 'user5@'),
  'DE-26-01,사업 1,과정 6,2026-12-07,2026-11-27,30,단기,조직 단위 1,user1@example.com,',
  ',사업 1,과정 7,2026-11-23,2026-12-18,30,단기,조직 단위 1,unknown@example.com,',
  'UX-26-03,사업 1,과정 8,2026-12-01,2027-01-29,30,단기,조직 단위 1,user1@example.com,user5@example.com',
];
const people = new Map(['예시 사용자 1', '예시 사용자 2', '예시 사용자 3', '예시 사용자 4', '예시 사용자 5'].map((name, index) => [`user${index + 1}@example.com`, name]));

export const csvTemplate = [headers.join(','), ...sample].join('\r\n');
export const mockCourses = () => new Map([['CLOUD-26-03', existing.split(',')]]);
export type Verdict = '추가' | '변경' | '그대로' | '오류';
export type CsvRow = { line: number; fields: string[]; verdict: Verdict; detail: string; assignees: string };

export class CsvValidationError extends Error {}

export function readCsvTable(text: string, requiredColumns = headers.slice(0, 8)) {
  // Quoted fields can contain commas, escaped quotes and line breaks.
  const source = text.replace(/^\uFEFF/, '');
  const field = /(?:"((?:[^"]|"")*)"|([^",\r\n]*))(,|\r\n|\n|\r|$)/gy;
  const records: string[][] = [];
  let row: string[] = [];
  let offset = 0;
  while (offset < source.length) {
    const match = field.exec(source);
    if (!match || !match[0]) throw new CsvValidationError('CSV의 따옴표 형식을 확인해 주세요.');
    offset = field.lastIndex;
    row.push((match[1]?.replaceAll('""', '"') ?? match[2]).trim());
    if (match[3] !== ',') {
      if (row.some(Boolean) || row.length > 1) records.push(row);
      row = [];
    }
  }
  if (row.length) records.push([...row, '']);
  const columns = records.shift() ?? [];
  if (!columns.length || new Set(columns).size !== columns.length || requiredColumns.some(header => !columns.includes(header))) {
    throw new CsvValidationError('필수 열이 없거나 중복되었습니다. CSV 양식의 헤더를 확인해 주세요.');
  }
  for (const record of records) {
    if (record.length !== columns.length) throw new CsvValidationError('헤더와 데이터 행의 열 개수가 다릅니다.');
  }
  return { columns, records };
}

export function readCsv(text: string) {
  const { columns, records } = readCsvTable(text);
  if (headers.some(header => !columns.includes(header))) throw new CsvValidationError('필수 열을 확인해 주세요.');
  return records.map(record => headers.map(header => record[columns.indexOf(header)]));
}

export function isDate(value: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(value);
  return Number.isFinite(date.valueOf()) && date.toISOString().slice(0, 10) === value;
}

export function reviewCsv(records: string[][], courses: Map<string, string[]>, business: string): CsvRow[] {
  const seen = new Set<string>();
  return records.map((fields, index) => {
    const [key, rowBusiness, name, start, end, capacity, length, org, ...assignments] = fields;
    const emails = [...new Set(assignments.flatMap(value => value.split(';').map(email => email.trim()).filter(Boolean)))];
    const unknown = emails.some(email => !people.has(email));
    const assignees = emails.map(email => people.get(email) ?? '미확인 사용자').join(' · ');
    const problems = [
      !key && '외부키 누락',
      key && seen.has(key) && '파일 내 외부키 중복',
      rowBusiness !== business && '현재 사업과 일치하지 않습니다.',
      (!name || !length || !org || !/^\d+$/.test(capacity) || !Number.isSafeInteger(Number(capacity))) && '과정 필수값 확인 필요',
      (!isDate(start) || !isDate(end)) ? '날짜 형식 확인 필요' : end < start && '종료일이 시작일보다 빠릅니다.',
    ].filter(Boolean);
    seen.add(key);
    const previous = courses.get(key);
    const verdict = problems.length ? '오류' : !previous ? '추가' : fields.every((value, i) => value === previous[i]) ? '그대로' : '변경';
    const detail = verdict === '오류' ? problems.join(' · ') : verdict === '변경' ? '기존 과정 정보 변경' : verdict === '그대로' ? '변경 사항 없음' : '필수값·외부키 확인 완료';
    return { line: index + 1, fields, verdict, assignees, detail: unknown ? detail + ' · 담당자 확인 필요' : detail };
  });
}

export function applyCsvReview(rows: CsvRow[], courses: Map<string, string[]>) {
  if (rows.some(row => row.verdict === '오류')) throw new Error('오류 행을 수정한 후 적용해 주세요.');
  const next = new Map(courses);
  for (const row of rows) {
    if (row.verdict === '추가' || row.verdict === '변경') next.set(row.fields[0], [...row.fields]);
  }
  return next;
}
