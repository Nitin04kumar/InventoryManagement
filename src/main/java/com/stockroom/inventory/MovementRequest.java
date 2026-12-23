package com.stockroom.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record MovementRequest(
		@NotBlank String productId,
		@NotBlank String kind,
		@Min(1) int quantity,
		String contact) {
}
