package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.InventoryRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryRecordRepository extends JpaRepository<InventoryRecordEntity, String> {
}

