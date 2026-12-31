package com.bezkoder.spring.jpa.postgresql.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.bezkoder.spring.jpa.postgresql.entity.AdminUser;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminApprovalStatus;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminUserRole;

import jakarta.persistence.LockModeType;

public interface AdminUserRepository extends JpaRepository<AdminUser, Long> {

	List<AdminUser> findAllByOrderByEmailAsc();

	Optional<AdminUser> findByEmailIgnoreCase(String email);

	Optional<AdminUser> findByUsernameIgnoreCase(String username);

	/** Row lock so parallel failed logins cannot overwrite each other's attempt count. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from AdminUser u where lower(u.username) = :identifier or lower(u.email) = :identifier")
	Optional<AdminUser> findForLogin(@Param("identifier") String identifier);

	List<AdminUser> findAllByApprovalStatusOrderByCreatedAtDesc(AdminApprovalStatus approvalStatus);

	List<AdminUser> findAllByRole(AdminUserRole role);

	boolean existsByEmailIgnoreCase(String email);

	boolean existsByUsernameIgnoreCase(String username);
}
