package com.wms.demo.persistence.entity;

import com.wms.demo.domain.PlanStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "inbound_plan")
public class InboundPlanEntity {
    @Id
    @Column(length = 32)
    private String id;

    @Column(nullable = false, unique = true, length = 32)
    private String planNo;

    @Column(nullable = false, length = 80)
    private String cargoOwner;

    @Column(nullable = false, length = 80)
    private String warehouseName;

    @Column(nullable = false)
    private int cabinetCount;

    @Column(nullable = false)
    private int itemCount;

    @Column(nullable = false)
    private LocalDateTime reservationTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PlanStatus status;

    private LocalDateTime startedAt;
    private LocalDateTime completedAt;

    protected InboundPlanEntity() {
    }

    public InboundPlanEntity(String id, String planNo, String cargoOwner, String warehouseName,
                             int cabinetCount, int itemCount, LocalDateTime reservationTime,
                             PlanStatus status) {
        this.id = id;
        this.planNo = planNo;
        this.cargoOwner = cargoOwner;
        this.warehouseName = warehouseName;
        this.cabinetCount = cabinetCount;
        this.itemCount = itemCount;
        this.reservationTime = reservationTime;
        this.status = status;
    }

    public String getId() {
        return id;
    }

    public String getPlanNo() {
        return planNo;
    }

    public String getCargoOwner() {
        return cargoOwner;
    }

    public String getWarehouseName() {
        return warehouseName;
    }

    public int getCabinetCount() {
        return cabinetCount;
    }

    public int getItemCount() {
        return itemCount;
    }

    public LocalDateTime getReservationTime() {
        return reservationTime;
    }

    public PlanStatus getStatus() {
        return status;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void start(LocalDateTime time) {
        this.status = PlanStatus.IN_PROGRESS;
        this.startedAt = time;
    }

    public void complete(LocalDateTime time) {
        this.status = PlanStatus.COMPLETED;
        this.completedAt = time;
    }
}

