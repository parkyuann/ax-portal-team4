-- ---------------------------------------------------------
-- DOC06 파일 교체
--   교체 중에도 이전 판이 검색과 열람에 쓰여야 한다(명세 DOC06). 현재 파일과 색인은
--   그대로 두고, 새 파일은 pending_* 컬럼에 따로 둔다. 새 색인이 READY가 되는 순간
--   한 번에 바꾼다.
--   pending_file_version은 색인 행의 (document_id, file_version) 유일 제약 때문에
--   한 번 쓴 번호를 다시 쓰지 않는다.
-- ---------------------------------------------------------
ALTER TABLE documents ADD COLUMN pending_storage_path varchar(500) NULL;
ALTER TABLE documents ADD COLUMN pending_file_name    varchar(255) NULL;
ALTER TABLE documents ADD COLUMN pending_file_size    bigint       NULL;
ALTER TABLE documents ADD COLUMN pending_file_hash    varchar(64)  NULL;
ALTER TABLE documents ADD COLUMN pending_file_version int          NULL;

-- 색인이 실패했을 때 다시 요청한 횟수와 다음 요청 시각(명세 DOC06 재시도)
ALTER TABLE documents ADD COLUMN index_attempts        int         NOT NULL DEFAULT 0;
ALTER TABLE documents ADD COLUMN index_next_attempt_at timestamptz NULL;

ALTER TABLE documents ADD CONSTRAINT ck_documents_index_attempts
    CHECK (index_attempts >= 0);

-- 새 파일의 다섯 값은 함께 있거나 함께 없다
ALTER TABLE documents ADD CONSTRAINT ck_documents_pending_all_or_none CHECK (
    (pending_storage_path IS NULL AND pending_file_name IS NULL AND pending_file_size IS NULL
        AND pending_file_hash IS NULL AND pending_file_version IS NULL)
    OR
    (pending_storage_path IS NOT NULL AND pending_file_name IS NOT NULL
        AND pending_file_size IS NOT NULL AND pending_file_hash IS NOT NULL
        AND pending_file_version IS NOT NULL)
);

-- 교체는 파일 문서에만 있고, 새 번호는 현재 번호보다 커야 한다
ALTER TABLE documents ADD CONSTRAINT ck_documents_pending_is_file
    CHECK (pending_storage_path IS NULL OR source_type = 'FILE');

ALTER TABLE documents ADD CONSTRAINT ck_documents_pending_version
    CHECK (pending_file_version IS NULL OR pending_file_version > file_version);
