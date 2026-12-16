-- 개인 노트 색인. document_chunks.source_type에 NOTE를 추가한다.
-- 테이블은 PostgreSQL 전용(V80)이라 이 변경도 vendor/postgresql에만 둔다. H2 테스트에는 테이블이 없다.

ALTER TABLE document_chunks DROP CONSTRAINT ck_document_chunks_source_type;

ALTER TABLE document_chunks ADD CONSTRAINT ck_document_chunks_source_type
    CHECK (source_type IN ('KB', 'GLOSSARY', 'MEETING', 'POST', 'NOTE'));
