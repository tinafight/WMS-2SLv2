package com.wms.demo.web.dto;

public record PalletResponse(
        String id,
        String palletNo,
        String itemId,
        String cabinetNo,
        String sku,
        String productName,
        int quantity,
        String locationCode
) {
}

