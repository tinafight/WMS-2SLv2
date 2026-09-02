package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.InboundPlanEntity;
import com.wms.demo.domain.PlanStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InboundPlanRepository extends JpaRepository<InboundPlanEntity, String> {
    List<InboundPlanEntity> findAllByOrderByPlanNoAsc();

    List<InboundPlanEntity> findAllByStatusOrderByPlanNoAsc(PlanStatus status);
}

