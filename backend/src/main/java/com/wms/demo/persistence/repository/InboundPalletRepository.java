package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.InboundPalletEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InboundPalletRepository extends JpaRepository<InboundPalletEntity, String> {
    List<InboundPalletEntity> findAllByPlanIdOrderByPalletNoAsc(String planId);

    List<InboundPalletEntity> findAllByPlanIdAndLocationCodeIsNotNull(String planId);
}

