package com.bezkoder.spring.jpa.postgresql.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** File bytes for an admission document, kept apart so listing documents stays cheap. */
@Entity
@Table(name = "admission_document_files")
public class AdmissionDocumentFile {

	@Id
	@Column(name = "storage_key", length = 64)
	private String storageKey;

	@Column(name = "application_id", nullable = false)
	private Long applicationId;

	@Column(name = "size_bytes", nullable = false)
	private long sizeBytes;

	@Column(nullable = false, columnDefinition = "BYTEA")
	private byte[] content;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected AdmissionDocumentFile() {
	}

	public AdmissionDocumentFile(String storageKey, Long applicationId, byte[] content) {
		this.storageKey = storageKey;
		this.applicationId = applicationId;
		this.content = content;
		this.sizeBytes = content.length;
		this.createdAt = Instant.now();
	}

	public byte[] getContent() { return content; }
}
