package com.bezkoder.spring.jpa.postgresql.service.impl;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.bezkoder.spring.jpa.postgresql.entity.AdmissionDocumentFile;
import com.bezkoder.spring.jpa.postgresql.exception.BadRequestException;
import com.bezkoder.spring.jpa.postgresql.exception.ResourceNotFoundException;
import com.bezkoder.spring.jpa.postgresql.repository.AdmissionDocumentFileRepository;
import com.bezkoder.spring.jpa.postgresql.service.FileStorageService;

/**
 * Stores admission documents in PostgreSQL so they survive restarts on hosts with
 * ephemeral disks. Files uploaded before this change are still read from local disk.
 */
@Service
public class DatabaseFileStorageService implements FileStorageService {

	private static final String KEY_PREFIX = "db:";

	private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
			".pdf", ".doc", ".docx", ".jpg", ".jpeg", ".png");

	private final AdmissionDocumentFileRepository repository;
	private final LocalFileStorageService legacyStorage;
	private final long maxTotalBytes;

	public DatabaseFileStorageService(
			AdmissionDocumentFileRepository repository,
			@Value("${app.upload.dir:./uploads}") String legacyUploadDir,
			@Value("${app.upload.max-total-mb:250}") long maxTotalMb) {
		this.repository = repository;
		this.legacyStorage = new LocalFileStorageService(legacyUploadDir);
		this.maxTotalBytes = maxTotalMb * 1024 * 1024;
	}

	@Override
	@Transactional
	public String storeAdmissionDocument(Long applicationId, String docType, MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new BadRequestException("Uploaded file is empty.");
		}
		String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "";
		int dot = name.lastIndexOf('.');
		String extension = dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
		if (!ALLOWED_EXTENSIONS.contains(extension)) {
			throw new BadRequestException("File type not allowed. Use PDF, DOC, DOCX, JPG, or PNG.");
		}
		if (repository.totalSizeBytes() + file.getSize() > maxTotalBytes) {
			throw new BadRequestException(
					"Document uploads are temporarily unavailable. Please contact the school office.");
		}

		byte[] content;
		try {
			content = file.getBytes();
		} catch (IOException ex) {
			throw new BadRequestException("Could not store uploaded file.");
		}
		String key = UUID.randomUUID().toString();
		repository.save(new AdmissionDocumentFile(key, applicationId, content));
		return KEY_PREFIX + key;
	}

	@Override
	public Resource loadAsResource(String storedPath) {
		if (!isDatabaseKey(storedPath)) {
			return legacyStorage.loadAsResource(storedPath);
		}
		return repository.findById(storedPath.substring(KEY_PREFIX.length()))
				.<Resource>map(file -> new ByteArrayResource(file.getContent()))
				.orElseThrow(() -> new ResourceNotFoundException("File not found."));
	}

	@Override
	@Transactional
	public void deleteStoredFile(String storedPath) {
		if (isDatabaseKey(storedPath)) {
			repository.deleteByStorageKey(storedPath.substring(KEY_PREFIX.length()));
		} else {
			legacyStorage.deleteStoredFile(storedPath);
		}
	}

	private static boolean isDatabaseKey(String storedPath) {
		return storedPath != null && storedPath.startsWith(KEY_PREFIX);
	}
}
