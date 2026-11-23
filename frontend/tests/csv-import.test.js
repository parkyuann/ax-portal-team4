import assert from 'node:assert/strict';
import { test } from 'node:test';
import { applyCsvReview, readCsv, reviewCsv, mockCourses, csvTemplate, CsvValidationError } from '../src/dev/csvImportMock.ts';

test('W14 예시 CSV는 추가 3, 변경 1, 오류 2이며 Dry Run은 원본을 변경하지 않는다', () => {
  const baseline = mockCourses();
  const records = readCsv(csvTemplate);
  const rows = reviewCsv(records, baseline, '사업 1');
  assert.deepEqual(rows.map(row => row.verdict), ['추가', '추가', '변경', '오류', '오류', '추가']);
  assert.match(rows[3].detail, /종료일이 시작일보다 빠릅니다/);
  assert.match(rows[4].detail, /외부키 누락/);
  assert.equal(baseline.size, 1);
  assert.match(baseline.get('CLOUD-26-03').at(-1), /user2/);
});

test('BOM, 열 순서, 따옴표 안의 쉼표·개행·이스케이프와 공동 담당자를 읽는다', () => {
  const [header, record] = csvTemplate.split('\r\n');
  const columns = header.split(',');
  const fields = record.split(',');
  fields[2] = '"예시, ""과정""\nA"';
  fields[8] = 'user1@example.com;user2@example.com';
  const text = '\uFEFF' + columns.toReversed().join(',') + '\r\n' + fields.toReversed().join(',');
  const rows = reviewCsv(readCsv(text), mockCourses(), '사업 1');
  assert.equal(rows[0].fields[2], '예시, "과정"\nA');
  assert.equal(rows[0].assignees, '예시 사용자 1 · 예시 사용자 2');
  assert.equal(rows[0].verdict, '추가');
});

test('C03 같은 입력을 적용한 뒤 재검증하면 그대로이며 누락 과정은 유지한다', () => {
  const records = readCsv(csvTemplate).filter((_, index) => [0, 1, 2, 5].includes(index));
  const previous = mockCourses();
  const baseline = applyCsvReview(reviewCsv(records, previous, '사업 1'), previous);
  assert.equal(previous.size, 1);
  assert.ok(reviewCsv(records, baseline, '사업 1').every(row => row.verdict === '그대로'));
  reviewCsv([], baseline, '사업 1');
  assert.equal(baseline.size, 4);
  const changed = structuredClone(records);
  changed[0][4] = '2027-02-06';
  assert.equal(reviewCsv(changed, baseline, '사업 1').filter(row => row.verdict === '변경').length, 1);
});

test('C05 빈 외부키, 잘못된 날짜, 중복 키, 사업 불일치를 행별로 구분한다', () => {
  const rows = readCsv(csvTemplate);
  rows[0][3] = '2026-02-30';
  rows[1][0] = rows[0][0];
  rows[2][1] = '사업 2';
  const result = reviewCsv(rows, mockCourses(), '사업 1');
  assert.match(result[0].detail, /날짜 형식/);
  assert.match(result[1].detail, /외부키 중복/);
  assert.match(result[2].detail, /현재 사업/);
  assert.equal(result[5].verdict, '추가');
});

test('헤더·열 개수·CSV 형식 실패와 헤더만 있는 결과 없음을 구분한다', () => {
  const [header, record] = csvTemplate.split('\r\n');
  assert.deepEqual(readCsv(header), []);
  assert.throws(() => readCsv('name\n과정'), CsvValidationError);
  assert.throws(() => readCsv(header + '\n' + record + ',extra'), CsvValidationError);
  assert.throws(() => readCsv(header + '\n"닫히지 않은 값'), CsvValidationError);
  const duplicate = header.replace('business', 'name');
  assert.throws(() => readCsv(duplicate), CsvValidationError);
});

test('없는 담당자는 경고하며 정원 0은 기존 과정 규칙과 동일하게 허용한다', () => {
  const [fields] = readCsv(csvTemplate);
  fields[5] = '0';
  fields[8] = 'unknown@example.com';
  const [row] = reviewCsv([fields], mockCourses(), '사업 1');
  assert.equal(row.verdict, '추가');
  assert.match(row.detail, /담당자 확인 필요/);
});

test('오류가 섞인 적용은 전체 보류하고 기존 목업 데이터를 보존한다', () => {
  const baseline = mockCourses();
  assert.throws(() => applyCsvReview(reviewCsv(readCsv(csvTemplate), baseline, '사업 1'), baseline), /오류 행/);
  assert.equal(baseline.size, 1);
  assert.match(baseline.get('CLOUD-26-03').at(-1), /user2/);
});
