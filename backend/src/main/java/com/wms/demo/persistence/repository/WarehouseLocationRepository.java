package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.WarehouseLocationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WarehouseLocationRepository extends JpaRepository<WarehouseLocationEntity, String> {
    List<WarehouseLocationEntity> findAllByOrderByCodeAsc();
}

