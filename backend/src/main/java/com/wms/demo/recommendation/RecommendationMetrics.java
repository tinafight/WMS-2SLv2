package com.wms.demo.recommendation;

import java.util.List;

public record RecommendationMetrics(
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
        String reason
) {
    public RecommendationMetrics {
        aisles = List.copyOf(aisles);
    }
}

