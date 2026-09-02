package com.wms.demo.recommendation;

public record PalletDemand(String palletId, String cabinetNo, String sku, String productName, int quantity) {
    public String concentrationKey() {
        return cabinetNo + "\u0000" + sku;
    }
}

