package com.stockroom.inventory;

import java.time.Instant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record SyncMovementRequest(
		@NotBlank String id,
		@NotBlank String productId,
		@NotBlank String kind,
		@Min(1) int quantity,
		String contact,
		Instant createdAt,
		String productName,
		String productUnit) {
}
