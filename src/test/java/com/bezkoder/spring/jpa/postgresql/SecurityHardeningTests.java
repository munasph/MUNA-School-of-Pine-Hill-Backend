package com.bezkoder.spring.jpa.postgresql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.bezkoder.spring.jpa.postgresql.entity.AdminUser;
import com.bezkoder.spring.jpa.postgresql.entity.SiteSettings;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminApprovalStatus;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminUserRole;
import com.bezkoder.spring.jpa.postgresql.repository.AdminUserRepository;
import com.bezkoder.spring.jpa.postgresql.repository.AdmissionApplicationRepository;
import com.bezkoder.spring.jpa.postgresql.repository.AdmissionDocumentFileRepository;
import com.bezkoder.spring.jpa.postgresql.repository.AdmissionDocumentRepository;
import com.bezkoder.spring.jpa.postgresql.repository.AuditLogRepository;
import com.bezkoder.spring.jpa.postgresql.repository.SiteSettingsRepository;
import com.bezkoder.spring.jpa.postgresql.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityHardeningTests {

	private static final String PASSWORD = "correct-horse-battery";

	@Autowired MockMvc mvc;
	@Autowired AdminUserRepository users;
	@Autowired AuditLogRepository auditLogs;
	@Autowired SiteSettingsRepository settings;
	@Autowired AdmissionApplicationRepository applications;
	@Autowired AdmissionDocumentRepository documents;
	@Autowired AdmissionDocumentFileRepository files;
	@Autowired PasswordEncoder encoder;
	@Autowired JwtService jwt;
	@Autowired ObjectMapper mapper;

	@Test
	void onlySuperAdminsCanManageUsers() throws Exception {
		AdminUser boss = user(AdminUserRole.SUPER_ADMIN);
		String body = "{\"email\":\"x@example.com\",\"password\":\"password123\",\"role\":\"SUPER_ADMIN\"}";

		for (AdminUserRole role : List.of(AdminUserRole.EDITOR, AdminUserRole.ADMIN)) {
			String token = bearer(user(role));
			mvc.perform(get("/api/admin/users").header("Authorization", token)).andExpect(status().isForbidden());
			mvc.perform(post("/api/admin/users").header("Authorization", token)
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
			mvc.perform(put("/api/admin/users/" + boss.getId()).header("Authorization", token)
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
			mvc.perform(delete("/api/admin/users/" + boss.getId()).header("Authorization", token))
					.andExpect(status().isForbidden());
			mvc.perform(get("/api/admin/admissions").header("Authorization", token)).andExpect(status().isOk());
			assertThat(mvc.perform(get("/api/admin/modules").header("Authorization", token))
					.andReturn().getResponse().getContentAsString()).doesNotContain("/api/admin/users");
		}

		mvc.perform(get("/api/admin/users").header("Authorization", bearer(boss))).andExpect(status().isOk());
	}

	@Test
	void existingTokensFollowCurrentAccountState() throws Exception {
		AdminUser admin = user(AdminUserRole.SUPER_ADMIN);
		String token = bearer(admin);
		mvc.perform(get("/api/admin/staff").header("Authorization", token)).andExpect(status().isOk());

		admin.setRole(AdminUserRole.EDITOR);
		admin = users.save(admin);
		mvc.perform(get("/api/admin/staff").header("Authorization", token)).andExpect(status().isForbidden());
		mvc.perform(get("/api/admin/admissions").header("Authorization", token)).andExpect(status().isOk());

		admin.setActive(false);
		users.save(admin);
		mvc.perform(get("/api/admin/admissions").header("Authorization", token)).andExpect(status().isForbidden());

		users.deleteById(admin.getId());
		mvc.perform(get("/api/admin/admissions").header("Authorization", token)).andExpect(status().isForbidden());
	}

	@Test
	void failedLoginsPersistAndLockTheAccount() throws Exception {
		AdminUser admin = user(AdminUserRole.ADMIN);
		long auditsBefore = auditLogs.count();

		for (int i = 0; i < 5; i++) {
			login(i % 2 == 0 ? admin.getUsername() : admin.getEmail(), "wrong-password")
					.andExpect(status().isUnauthorized());
		}

		AdminUser locked = users.findById(admin.getId()).orElseThrow();
		assertThat(locked.getFailedLoginAttempts()).isEqualTo(5);
		assertThat(locked.getLockoutUntil()).isAfter(Instant.now());
		assertThat(auditLogs.count()).isEqualTo(auditsBefore + 5);
		login(admin.getUsername(), PASSWORD).andExpect(status().isUnauthorized());

		locked.setLockoutUntil(Instant.now().minusSeconds(1));
		users.save(locked);
		login(admin.getUsername(), "wrong-password").andExpect(status().isUnauthorized());
		assertThat(users.findById(admin.getId()).orElseThrow().getFailedLoginAttempts()).isEqualTo(1);
		login(admin.getUsername(), PASSWORD).andExpect(status().isOk());
	}

	@Test
	void longUnknownIdentifierIsRejectedCleanly() throws Exception {
		login("a".repeat(150), "wrong-password").andExpect(status().isUnauthorized());
	}

	@Test
	void pendingInvitesCannotBeApprovedDirectly() throws Exception {
		AdminUser boss = user(AdminUserRole.SUPER_ADMIN);
		AdminUser invited = user(AdminUserRole.EDITOR);
		invited.setApprovalStatus(AdminApprovalStatus.PENDING);
		users.save(invited);

		mvc.perform(patch("/api/admin/staff/" + invited.getId() + "/approve")
				.header("Authorization", bearer(boss))).andExpect(status().isNotFound());
		assertThat(users.findById(invited.getId()).orElseThrow().getApprovalStatus())
				.isEqualTo(AdminApprovalStatus.PENDING);
	}

	@Test
	void uploadedDocumentsAreStoredInTheDatabase() throws Exception {
		SiteSettings site = settings.findById(SiteSettings.SINGLETON_ID).orElseGet(SiteSettings::new);
		site.setAdmissionsOpen(true);
		site.setAdmissionRequiredDocumentTypes("[\"REPORT_CARD\"]");
		settings.save(site);
		String token = bearer(user(AdminUserRole.ADMIN));
		byte[] bytes = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);

		String appId = mapper.readTree(upload("report.pdf", bytes).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString()).get("applicationId").asText();
		Long id = applications.findAll().stream()
				.filter(a -> appId.equals(a.getApplicationId())).findFirst().orElseThrow().getId();
		Long docId = documents.findAllByApplicationIdOrderByUploadedAtDesc(id).get(0).getId();

		assertThat(files.totalSizeBytes()).isEqualTo(bytes.length);
		mvc.perform(get("/api/admin/admission-documents/" + docId + "/download").header("Authorization", token))
				.andExpect(status().isOk()).andExpect(content().bytes(bytes));

		upload("virus.exe", bytes).andExpect(status().isBadRequest());

		mvc.perform(delete("/api/admin/admissions/" + id).header("Authorization", token))
				.andExpect(status().is2xxSuccessful());
		assertThat(files.count()).isZero();
	}

	private ResultActions upload(String filename, byte[] bytes) throws Exception {
		String application = """
				{"firstName":"Test","lastName":"Student","gender":"Male","dob":"2018-01-01",
				"streetAddress":"1 Main St","city":"Pine Hill","state":"NJ","zip":"08021",
				"classApplying":"Grade 1","parent1Name":"Test Parent","parent1Phone":"5555555555",
				"parent1Email":"parent@example.com"}
				""";
		return mvc.perform(multipart("/api/admission/with-documents")
				.file(new MockMultipartFile("application", "", "application/json",
						application.getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("files", filename, "application/pdf", bytes))
				.param("docTypes", "REPORT_CARD"));
	}

	private ResultActions login(String identifier, String password) throws Exception {
		return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(java.util.Map.of("username", identifier, "password", password))));
	}

	private String bearer(AdminUser user) {
		return "Bearer " + jwt.generateToken(user.getEmail(), List.of(user.getRole().name()));
	}

	private AdminUser user(AdminUserRole role) {
		String name = "u" + UUID.randomUUID().toString().substring(0, 8);
		AdminUser user = new AdminUser();
		user.setUsername(name);
		user.setEmail(name + "@example.com");
		user.setPasswordHash(encoder.encode(PASSWORD));
		user.setRole(role);
		return users.save(user);
	}
}
