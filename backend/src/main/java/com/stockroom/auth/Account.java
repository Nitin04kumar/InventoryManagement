package com.stockroom.auth;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("accounts")
public record Account(
		@Id String id,
		String tenantId,
		String name,
		String businessName,
		@Indexed(unique = true) String email,
		String passwordHash,
		Instant createdAt) {
}
