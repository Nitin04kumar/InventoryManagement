package com.stockroom.inventory;

import java.time.Instant;

public record MovementResponse(
		String id,
		String productId,
		String kind,
		int quantity,
		String contact,
		String date,
		Instant createdAt,
		String productName,
		String productUnit) {

	static MovementResponse from(Movement movement) {
		return new MovementResponse(
				movement.id(),
				movement.productId(),
				movement.kind(),
				movement.quantity(),
				movement.contact(),
				movement.createdAt().toString(),
				movement.createdAt(),
				movement.productName(),
				movement.productUnit());
	}
}
