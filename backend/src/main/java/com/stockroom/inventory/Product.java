package com.stockroom.inventory;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("products")
public record Product(
		@Id String id,
		@Indexed
		String tenantId,
		String name,
		String category,
		String unit,
		int quantity,
		int minimum,
		String color,
		String symbol) {
}
