package com.wms.demo.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "inbound_item")
public class InboundItemEntity {
    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false, length = 32)
    private String planId;

    @Column(nullable = false, length = 32)
    private String cabinetNo;

    @Column(nullable = false, length = 32)
    private String sku;

    @Column(nullable = false, length = 120)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private int maxPalletCapacity;

    protected InboundItemEntity() {
    }

    public InboundItemEntity(String id, String planId, String cabinetNo, String sku,
                             String productName, int quantity, int maxPalletCapacity) {
        this.id = id;
        this.planId = planId;
        this.cabinetNo = cabinetNo;
        this.sku = sku;
        this.productName = productName;
        this.quantity = quantity;
        this.maxPalletCapacity = maxPalletCapacity;
    }

    public String getId() {
        return id;
    }

    public String getPlanId() {
        return planId;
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

    public int getMaxPalletCapacity() {
        return maxPalletCapacity;
    }

    public void setMaxPalletCapacity(int maxPalletCapacity) {
        this.maxPalletCapacity = maxPalletCapacity;
    }
}

