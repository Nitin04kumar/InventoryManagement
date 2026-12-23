package com.stockroom.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record ProductRequest(
		@NotBlank String name,
		String category,
		@NotBlank String unit,
		@Min(0) int quantity,
		@Min(0) int minimum,
		String color,
		String symbol) {
}
