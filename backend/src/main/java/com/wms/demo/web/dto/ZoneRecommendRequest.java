package com.wms.demo.web.dto;

import com.wms.demo.domain.RecommendationMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ZoneRecommendRequest(
        @NotEmpty List<String> itemIds,
        @NotEmpty List<@Valid ZoneSelection> zones,
        @NotNull RecommendationMode mode
) {
}

