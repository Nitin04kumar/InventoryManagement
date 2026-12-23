package com.stockroom.inventory;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {
	@Mock
	private ProductRepository products;

	@Mock
	private MovementRepository movements;

	@InjectMocks
	private InventoryService inventory;

	@Test
	void syncRejectsProductIdsOwnedByAnotherTenant() {
		Product foreignProduct = new Product("product-1", "tenant-b", "Item", "Other", "Piece", 1, 0, "blue", "◈");
		when(products.findById("product-1")).thenReturn(Optional.of(foreignProduct));
		SyncRequest request = new SyncRequest(
				List.of(new SyncProductRequest("product-1", "Changed item", "Other", "Piece", 5, 0, "blue", "◈")),
				List.of(),
				List.of());

		assertThrows(ResponseStatusException.class, () -> inventory.sync("tenant-a", request));

		verify(products, never()).save(org.mockito.ArgumentMatchers.any(Product.class));
		verify(movements, never()).save(org.mockito.ArgumentMatchers.any(Movement.class));
	}
}
