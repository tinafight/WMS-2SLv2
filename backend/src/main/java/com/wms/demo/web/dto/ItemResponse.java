package com.wms.demo.web.dto;

public record ItemResponse(
        String id,
        String cabinetNo,
        String sku,
        String productName,
        int quantity,
        int maxPalletCapacity,
        int estimatedPalletCount
) {
}

