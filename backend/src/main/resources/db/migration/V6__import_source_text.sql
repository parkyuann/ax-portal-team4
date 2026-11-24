-- 가져오기 작업이 원본 CSV를 보관한다. 적용 직전에 현재 DB 기준으로 계획을 다시 세워
-- 미리보기와 같은지 본다(명세 IMP03 "적용 전 상태 재검증").
ALTER TABLE import_jobs ADD COLUMN source_text text NOT NULL DEFAULT '';
