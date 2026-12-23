package com.stockroom.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordResetService {
	private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetService.class);
	private static final long TOKEN_LIFETIME_SECONDS = 30 * 60;

	private final AccountRepository accounts;
	private final PasswordResetTokenRepository resetTokens;
	private final MongoTemplate mongoTemplate;
	private final PasswordEncoder passwordEncoder;
	private final ObjectProvider<JavaMailSender> mailSenders;
	private final SecureRandom secureRandom = new SecureRandom();
	private final String frontendUrl;
	private final String senderAddress;
	private final String mailHost;

	public PasswordResetService(
			AccountRepository accounts,
			PasswordResetTokenRepository resetTokens,
			MongoTemplate mongoTemplate,
			PasswordEncoder passwordEncoder,
			ObjectProvider<JavaMailSender> mailSenders,
			@Value("${app.frontend-url}") String frontendUrl,
			@Value("${app.mail.from}") String senderAddress,
			@Value("${spring.mail.host:}") String mailHost) {
		this.accounts = accounts;
		this.resetTokens = resetTokens;
		this.mongoTemplate = mongoTemplate;
		this.passwordEncoder = passwordEncoder;
		this.mailSenders = mailSenders;
		this.frontendUrl = frontendUrl;
		this.senderAddress = senderAddress;
		this.mailHost = mailHost;
	}

	public ResetRequestResponse requestReset(String emailAddress) {
		JavaMailSender mailSender = mailSenders.getIfAvailable();
		if (mailHost.isBlank() || mailSender == null) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Password reset email is not configured. Set the SMTP environment variables and try again.");
		}

		accounts.findByEmail(emailAddress.trim().toLowerCase(Locale.ROOT)).ifPresent(account -> {
			byte[] randomToken = new byte[32];
			secureRandom.nextBytes(randomToken);
			String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomToken);
			Instant expiresAt = Instant.now().plusSeconds(TOKEN_LIFETIME_SECONDS);
			PasswordResetToken resetToken = resetTokens.save(new PasswordResetToken(
					sha256(token),
					account.id(),
					expiresAt));

			String resetUrl = frontendUrl.replaceAll("/+$", "") + "/?resetToken=" + token;
			SimpleMailMessage message = new SimpleMailMessage();
			message.setFrom(senderAddress);
			message.setTo(account.email());
			message.setSubject("Reset your Stockroom password");
			message.setText("Hello " + account.name() + ",\n\n"
					+ "Use this link within 30 minutes to reset the password for "
					+ account.businessName() + ":\n\n" + resetUrl
					+ "\n\nIf you did not request this, you can ignore this email.");
			try {
				mailSender.send(message);
			} catch (MailException exception) {
				resetTokens.deleteById(resetToken.tokenHash());
				LOGGER.error("Could not send a password-reset email. Check the configured SMTP service.", exception);
			}
		});

		return new ResetRequestResponse(
				"If an account exists for that email, a password reset link has been sent.");
	}

	public void resetPassword(String token, String newPassword) {
		if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at most 72 bytes.");
		}
		Instant now = Instant.now();
		Query query = Query.query(Criteria.where("_id").is(sha256(token)).and("expiresAt").gt(now));
		PasswordResetToken resetToken = mongoTemplate.findAndRemove(query, PasswordResetToken.class);
		if (resetToken == null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This password reset link is invalid or expired.");
		}

		Account account = accounts.findById(resetToken.accountId())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "This password reset link is invalid or expired."));
		accounts.save(new Account(
				account.id(),
				account.tenantId(),
				account.name(),
				account.businessName(),
				account.email(),
				passwordEncoder.encode(newPassword),
				account.createdAt()));
	}

	private String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is not available.", exception);
		}
	}

	public record ResetRequestResponse(String message) {
	}
}
