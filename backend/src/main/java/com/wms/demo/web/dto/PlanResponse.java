package com.wms.demo.web.dto;

import com.wms.demo.domain.PlanStatus;

import java.time.LocalDateTime;

public record PlanResponse(
        String id,
        String planNo,
        String cargoOwner,
        String warehouseName,
        String productType,
        int cabinetCount,
        int itemCount,
        LocalDateTime reservationTime,
        PlanStatus status,
        String statusLabel,
        LocalDateTime startedAt,
        LocalDateTime completedAt
) {
}

