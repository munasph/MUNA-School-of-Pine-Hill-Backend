package com.bezkoder.spring.jpa.postgresql.security;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.bezkoder.spring.jpa.postgresql.entity.AdminUser;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminAccountStatus;
import com.bezkoder.spring.jpa.postgresql.entity.enums.AdminApprovalStatus;
import com.bezkoder.spring.jpa.postgresql.repository.AdminUserRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private final JwtService jwtService;
	private final AdminUserRepository adminUserRepository;

	public JwtAuthenticationFilter(JwtService jwtService, AdminUserRepository adminUserRepository) {
		this.jwtService = jwtService;
		this.adminUserRepository = adminUserRepository;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.startsWith("Bearer ")) {
			String token = header.substring(7);
			if (jwtService.isTokenValid(token)) {
				String email = jwtService.parseClaims(token).getSubject();
				// Use the account's current state so disabling or demoting a user applies immediately.
				if (email != null) {
					adminUserRepository.findByEmailIgnoreCase(email)
							.filter(JwtAuthenticationFilter::canSignIn)
							.ifPresent(user -> SecurityContextHolder.getContext().setAuthentication(
									new UsernamePasswordAuthenticationToken(user.getEmail(), null,
											List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())))));
				}
			}
		}

		filterChain.doFilter(request, response);
	}

	private static boolean canSignIn(AdminUser user) {
		return user.isActive()
				&& user.getAccountStatus() != AdminAccountStatus.DISABLED
				&& user.getApprovalStatus() == AdminApprovalStatus.APPROVED;
	}
}
