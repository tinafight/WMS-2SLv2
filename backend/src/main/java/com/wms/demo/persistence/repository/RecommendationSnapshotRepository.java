package com.wms.demo.persistence.repository;

import com.wms.demo.persistence.entity.RecommendationSnapshotEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecommendationSnapshotRepository extends JpaRepository<RecommendationSnapshotEntity, String> {
}

