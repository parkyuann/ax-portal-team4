export class CsvValidationError extends Error {}

// 헤더 행을 기준으로 CSV를 읽는다. 따옴표 안의 쉼표·줄바꿈·이스케이프한 따옴표를 지원한다.
export function readCsvTable(text: string, requiredColumns: string[]) {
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
  if (
    !columns.length ||
    new Set(columns).size !== columns.length ||
    requiredColumns.some((header) => !columns.includes(header))
  ) {
    throw new CsvValidationError('필수 열이 없거나 중복되었습니다. CSV 양식의 헤더를 확인해 주세요.');
  }
  for (const record of records) {
    if (record.length !== columns.length) throw new CsvValidationError('헤더와 데이터 행의 열 개수가 다릅니다.');
  }
  return { columns, records };
}
