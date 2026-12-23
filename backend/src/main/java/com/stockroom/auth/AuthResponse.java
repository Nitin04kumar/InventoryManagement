package com.stockroom.auth;

import java.time.Instant;

public record AuthResponse(
		String token,
		Instant expiresAt,
		UserResponse user) {

	public record UserResponse(String tenantId, String name, String email, String businessName) {
	}
}
