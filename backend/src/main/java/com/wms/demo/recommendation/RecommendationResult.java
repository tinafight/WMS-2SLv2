package com.wms.demo.recommendation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record RecommendationResult(
        Map<String, String> assignments,
        RecommendationMetrics metrics
) {
    public RecommendationResult {
        assignments = Collections.unmodifiableMap(new LinkedHashMap<>(assignments));
    }
}

