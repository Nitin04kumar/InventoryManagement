package com.stockroom.inventory;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class InventoryController {
	private final InventoryService inventory;

	public InventoryController(InventoryService inventory) {
		this.inventory = inventory;
	}

	@GetMapping("/products")
	public List<Product> getProducts(@AuthenticationPrincipal Jwt jwt) {
		return inventory.getProducts(tenantId(jwt));
	}

	@PostMapping("/products")
	@ResponseStatus(HttpStatus.CREATED)
	public Product createProduct(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProductRequest request) {
		return inventory.createProduct(tenantId(jwt), request);
	}

	@DeleteMapping("/products/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
		inventory.deleteProduct(tenantId(jwt), id);
	}

	@GetMapping("/movements")
	public List<MovementResponse> getMovements(@AuthenticationPrincipal Jwt jwt) {
		return inventory.getMovements(tenantId(jwt));
	}

	@PostMapping("/movements")
	@ResponseStatus(HttpStatus.CREATED)
	public MovementResponse createMovement(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MovementRequest request) {
		return inventory.createMovement(tenantId(jwt), request);
	}

	@PostMapping("/sync")
	public SyncResponse sync(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SyncRequest request) {
		return inventory.sync(tenantId(jwt), request);
	}

	private String tenantId(Jwt jwt) {
		return jwt.getClaimAsString("tenantId");
	}
}
