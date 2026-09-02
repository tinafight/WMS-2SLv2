package com.wms.demo.web.dto;

import com.wms.demo.domain.RecommendationMode;
import jakarta.validation.constraints.NotNull;

public record RecommendRequest(@NotNull RecommendationMode mode, boolean overwrite) {
}

