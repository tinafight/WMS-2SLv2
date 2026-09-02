package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.InboundItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InboundItemRepository extends JpaRepository<InboundItemEntity, String> {
    List<InboundItemEntity> findAllByPlanIdOrderByIdAsc(String planId);
}

