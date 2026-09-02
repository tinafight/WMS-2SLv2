package com.wms.demo.web.dto;

import com.wms.demo.domain.RecommendationMode;
import com.wms.demo.recommendation.RecommendationMetrics;

import java.util.List;

public record RecommendationSummaryResponse(
        RecommendationMode mode,
        String modeLabel,
        int palletCount,
        boolean mixed,
        int mixedGroupCount,
        int splitConcentrationUnitCount,
        int skuExtraAisleCount,
        int crossAisleCabinetCount,
        int cabinetExtraAisleCount,
        List<String> aisles,
        long aisleSeconds,
        long ySeconds,
        long totalOperationSeconds,
        long zPriority,
        int necessaryHalfGroupCount,
        String reason,
        String generatedAt
) {
    public static RecommendationSummaryResponse from(RecommendationMode mode,
                                                      RecommendationMetrics metrics,
                                                      String generatedAt) {
        return new RecommendationSummaryResponse(
                mode, mode.getLabel(), metrics.palletCount(), metrics.mixed(), metrics.mixedGroupCount(),
                metrics.splitConcentrationUnitCount(), metrics.skuExtraAisleCount(),
                metrics.crossAisleCabinetCount(), metrics.cabinetExtraAisleCount(), metrics.aisles(),
                metrics.aisleSeconds(), metrics.ySeconds(), metrics.totalOperationSeconds(), metrics.zPriority(),
                metrics.necessaryHalfGroupCount(), metrics.reason(), generatedAt
        );
    }
}

