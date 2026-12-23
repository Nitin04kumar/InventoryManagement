package com.stockroom.inventory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {
	private static final List<String> COLORS = List.of("sand", "yellow", "blue", "green", "purple", "charcoal");

	private final ProductRepository products;
	private final MovementRepository movements;

	public InventoryService(ProductRepository products, MovementRepository movements) {
		this.products = products;
		this.movements = movements;
	}

	public List<Product> getProducts(String tenantId) {
		return products.findAllByTenantId(tenantId);
	}

	public Product createProduct(String tenantId, ProductRequest request) {
		String category = request.category() == null || request.category().isBlank()
				? "Other"
				: request.category().trim();
		String color = request.color() == null || !COLORS.contains(request.color())
				? COLORS.get((int) (products.countByTenantId(tenantId) % COLORS.size()))
				: request.color();
		String symbol = request.symbol() == null || request.symbol().isBlank() ? "◈" : request.symbol();
		return products.save(new Product(
				UUID.randomUUID().toString(),
				tenantId,
				request.name().trim(),
				category,
				request.unit().trim(),
				request.quantity(),
				request.minimum(),
				color,
				symbol));
	}

	public void deleteProduct(String tenantId, String id) {
		if (!products.existsByIdAndTenantId(id, tenantId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found.");
		}
		products.deleteByIdAndTenantId(id, tenantId);
	}

	public List<MovementResponse> getMovements(String tenantId) {
		return movements.findAllByTenantId(tenantId, Sort.by(Sort.Direction.DESC, "createdAt"))
				.stream()
				.map(MovementResponse::from)
				.toList();
	}

	public MovementResponse createMovement(String tenantId, MovementRequest request) {
		if (!request.kind().equals("Received") && !request.kind().equals("Sent back")) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Movement kind must be Received or Sent back.");
		}

		Product product = products.findByIdAndTenantId(request.productId(), tenantId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found."));
		int newQuantity = request.kind().equals("Received")
				? Math.addExact(product.quantity(), request.quantity())
				: product.quantity() - request.quantity();
		if (newQuantity < 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity cannot exceed available stock.");
		}

		products.save(new Product(
				product.id(),
				product.tenantId(),
				product.name(),
				product.category(),
				product.unit(),
				newQuantity,
				product.minimum(),
				product.color(),
				product.symbol()));

		Instant createdAt = Instant.now();
		String contact = request.contact() == null || request.contact().isBlank()
				? "No supplier added"
				: request.contact().trim();
		Movement movement = movements.save(new Movement(
				UUID.randomUUID().toString(),
				tenantId,
				product.id(),
				request.kind(),
				request.quantity(),
				contact,
				createdAt,
				product.name(),
				product.unit()));
		return MovementResponse.from(movement);
	}

	public SyncResponse sync(String tenantId, SyncRequest request) {
		for (SyncProductRequest item : request.products()) {
			Product existing = products.findById(item.id()).orElse(null);
			if (existing != null && !existing.tenantId().equals(tenantId)) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "A synced item ID is already in use.");
			}
			String category = item.category() == null || item.category().isBlank()
					? "Other"
					: item.category().trim();
			String color = item.color() == null || !COLORS.contains(item.color())
					? COLORS.get((int) (products.countByTenantId(tenantId) % COLORS.size()))
					: item.color();
			String symbol = item.symbol() == null || item.symbol().isBlank() ? "◈" : item.symbol();
			products.save(new Product(
					item.id(),
					tenantId,
					item.name().trim(),
					category,
					item.unit().trim(),
					item.quantity(),
					item.minimum(),
					color,
					symbol));
		}

		for (String deletedProductId : request.deletedProductIds()) {
			products.deleteByIdAndTenantId(deletedProductId, tenantId);
		}

		for (SyncMovementRequest item : request.movements()) {
			Movement existing = movements.findById(item.id()).orElse(null);
			if (existing != null && !existing.tenantId().equals(tenantId)) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "A synced movement ID is already in use.");
			}
			if (!item.kind().equals("Received") && !item.kind().equals("Sent back")) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Movement kind must be Received or Sent back.");
			}
			Instant createdAt = item.createdAt() == null ? Instant.now() : item.createdAt();
			String contact = item.contact() == null || item.contact().isBlank()
					? "No supplier added"
					: item.contact().trim();
			movements.save(new Movement(
					item.id(),
					tenantId,
					item.productId(),
					item.kind(),
					item.quantity(),
					contact,
					createdAt,
					item.productName(),
					item.productUnit()));
		}

		return new SyncResponse(getProducts(tenantId), getMovements(tenantId));
	}
}
