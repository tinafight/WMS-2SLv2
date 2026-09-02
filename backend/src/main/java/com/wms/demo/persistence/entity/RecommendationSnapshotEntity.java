package com.wms.demo.persistence.entity;

import com.wms.demo.domain.RecommendationMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "recommendation_snapshot")
public class RecommendationSnapshotEntity {
    @Id
    @Column(length = 32)
    private String planId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private RecommendationMode mode;

    @Lob
    @Column(nullable = false, columnDefinition = "longtext")
    private String summaryJson;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    protected RecommendationSnapshotEntity() {
    }

    public RecommendationSnapshotEntity(String planId, RecommendationMode mode, String summaryJson,
                                        LocalDateTime updatedAt) {
        this.planId = planId;
        this.mode = mode;
        this.summaryJson = summaryJson;
        this.updatedAt = updatedAt;
    }

    public String getPlanId() {
        return planId;
    }

    public RecommendationMode getMode() {
        return mode;
    }

    public String getSummaryJson() {
        return summaryJson;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}

