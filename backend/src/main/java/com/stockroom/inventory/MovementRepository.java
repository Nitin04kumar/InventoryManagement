package com.stockroom.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.domain.Sort;

public interface MovementRepository extends MongoRepository<Movement, String> {
	java.util.List<Movement> findAllByTenantId(String tenantId, Sort sort);
}
