import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readCsvTable, CsvValidationError } from '../src/shared/csv.ts';

test('BOM, 열 순서, 따옴표 안의 쉼표·개행·이스케이프를 읽는다', () => {
  const text = '﻿b,a\r\n"예시, ""과정""\nA",1';
  const { columns, records } = readCsvTable(text, ['a', 'b']);
  assert.deepEqual(columns, ['b', 'a']);
  assert.deepEqual(records, [['예시, "과정"\nA', '1']]);
});

test('헤더만 있으면 결과가 없고, 필수·중복 헤더와 열 개수·따옴표 오류를 거절한다', () => {
  assert.deepEqual(readCsvTable('a,b', ['a']).records, []);
  assert.throws(() => readCsvTable('a\n1', ['b']), CsvValidationError);
  assert.throws(() => readCsvTable('a,a\n1,2', ['a']), CsvValidationError);
  assert.throws(() => readCsvTable('a,b\n1,2,3', ['a']), CsvValidationError);
  assert.throws(() => readCsvTable('a,b\n"닫히지 않은 값', ['a']), CsvValidationError);
});
