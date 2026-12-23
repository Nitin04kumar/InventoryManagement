package com.stockroom.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
	private static final Duration TOKEN_LIFETIME = Duration.ofHours(12);

	private final AccountRepository accounts;
	private final PasswordEncoder passwordEncoder;
	private final JwtEncoder jwtEncoder;

	public AuthService(AccountRepository accounts, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder) {
		this.accounts = accounts;
		this.passwordEncoder = passwordEncoder;
		this.jwtEncoder = jwtEncoder;
	}

	public AuthResponse signup(SignupRequest request) {
		String email = normalizeEmail(request.email());
		if (accounts.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
		}
		if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at most 72 bytes.");
		}

		String tenantId = UUID.randomUUID().toString();
		Account account = new Account(
				UUID.randomUUID().toString(),
				tenantId,
				request.name().trim(),
				request.businessName().trim(),
				email,
				passwordEncoder.encode(request.password()),
				Instant.now());
		try {
			return issueToken(accounts.save(account));
		} catch (DuplicateKeyException exception) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
		}
	}

	public AuthResponse login(LoginRequest request) {
		String email = normalizeEmail(request.email());
		Account account = accounts.findByEmail(email)
				.filter(candidate -> passwordEncoder.matches(request.password(), candidate.passwordHash()))
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email or password is incorrect."));
		return issueToken(account);
	}

	private AuthResponse issueToken(Account account) {
		Instant issuedAt = Instant.now();
		Instant expiresAt = issuedAt.plus(TOKEN_LIFETIME);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("stockroom")
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.subject(account.email())
				.claim("tenantId", account.tenantId())
				.claim("name", account.name())
				.claim("businessName", account.businessName())
				.build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(),
				claims)).getTokenValue();
		return new AuthResponse(
				token,
				expiresAt,
				new AuthResponse.UserResponse(
						account.tenantId(),
						account.name(),
						account.email(),
						account.businessName()));
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}
}
