package com.stockroom.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProductRepository extends MongoRepository<Product, String> {
	java.util.List<Product> findAllByTenantId(String tenantId);

	java.util.Optional<Product> findByIdAndTenantId(String id, String tenantId);

	boolean existsByIdAndTenantId(String id, String tenantId);

	long countByTenantId(String tenantId);

	void deleteByIdAndTenantId(String id, String tenantId);
}
