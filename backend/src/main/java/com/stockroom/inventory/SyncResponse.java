package com.stockroom.inventory;

import java.util.List;

public record SyncResponse(List<Product> products, List<MovementResponse> movements) {
}
