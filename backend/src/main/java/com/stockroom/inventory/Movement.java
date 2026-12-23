package com.stockroom.inventory;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("movements")
public record Movement(
		@Id String id,
		@Indexed
		String tenantId,
		String productId,
		String kind,
		int quantity,
		String contact,
		Instant createdAt,
		String productName,
		String productUnit) {
}
