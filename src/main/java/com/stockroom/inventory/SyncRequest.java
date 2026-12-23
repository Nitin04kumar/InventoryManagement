package com.stockroom.inventory;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record SyncRequest(
		@NotNull List<@Valid SyncProductRequest> products,
		@NotNull List<@Valid SyncMovementRequest> movements,
		@NotNull List<String> deletedProductIds) {
}
