--liquibase formatted sql

--changeset school:037-create-admission-document-files
CREATE TABLE admission_document_files (
    storage_key    VARCHAR(64) PRIMARY KEY,
    application_id BIGINT      NOT NULL REFERENCES admission_applications(id) ON DELETE CASCADE,
    size_bytes     BIGINT      NOT NULL,
    content        BYTEA       NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_admission_document_files_application ON admission_document_files (application_id);
