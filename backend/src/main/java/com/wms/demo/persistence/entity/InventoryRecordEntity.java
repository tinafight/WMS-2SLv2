package com.wms.demo.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "inventory_record")
public class InventoryRecordEntity {
    @Id
    @Column(length = 48)
    private String id;

    @Column(nullable = false, unique = true, length = 32)
    private String locationCode;

    @Column(nullable = false, length = 48)
    private String inventoryNo;

    @Column(nullable = false, length = 80)
    private String description;

    protected InventoryRecordEntity() {
    }

    public InventoryRecordEntity(String id, String locationCode, String inventoryNo, String description) {
        this.id = id;
        this.locationCode = locationCode;
        this.inventoryNo = inventoryNo;
        this.description = description;
    }

    public String getId() {
        return id;
    }

    public String getLocationCode() {
        return locationCode;
    }

    public String getInventoryNo() {
        return inventoryNo;
    }

    public String getDescription() {
        return description;
    }
}

