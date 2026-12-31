package com.bezkoder.spring.jpa.postgresql.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.bezkoder.spring.jpa.postgresql.entity.AdmissionDocumentFile;

public interface AdmissionDocumentFileRepository extends JpaRepository<AdmissionDocumentFile, String> {

	@Query("select coalesce(sum(f.sizeBytes), 0) from AdmissionDocumentFile f")
	long totalSizeBytes();

	@Modifying
	@Query("delete from AdmissionDocumentFile f where f.storageKey = :key")
	void deleteByStorageKey(@Param("key") String key);

	@Modifying
	@Query("delete from AdmissionDocumentFile f where f.applicationId = :applicationId")
	void deleteByApplication(@Param("applicationId") Long applicationId);
}
