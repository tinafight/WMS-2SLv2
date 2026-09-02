package com.wms.demo.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "inbound_pallet")
public class InboundPalletEntity {
    @Id
    @Column(length = 48)
    private String id;

    @Column(nullable = false, length = 32)
    private String planId;

    @Column(nullable = false, length = 40)
    private String itemId;

    @Column(nullable = false, unique = true, length = 48)
    private String palletNo;

    @Column(nullable = false, length = 32)
    private String cabinetNo;

    @Column(nullable = false, length = 32)
    private String sku;

    @Column(nullable = false, length = 120)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(length = 32)
    private String locationCode;

    protected InboundPalletEntity() {
    }

    public InboundPalletEntity(String id, String planId, String itemId, String palletNo,
                               String cabinetNo, String sku, String productName, int quantity) {
        this.id = id;
        this.planId = planId;
        this.itemId = itemId;
        this.palletNo = palletNo;
        this.cabinetNo = cabinetNo;
        this.sku = sku;
        this.productName = productName;
        this.quantity = quantity;
    }

    public String getId() {
        return id;
    }

    public String getPlanId() {
        return planId;
    }

    public String getItemId() {
        return itemId;
    }

    public String getPalletNo() {
        return palletNo;
    }

    public String getCabinetNo() {
        return cabinetNo;
    }

    public String getSku() {
        return sku;
    }

    public String getProductName() {
        return productName;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getLocationCode() {
        return locationCode;
    }

    public void assignLocation(String locationCode) {
        this.locationCode = locationCode;
    }

    public void clearLocation() {
        this.locationCode = null;
    }
}

