package com.wms.demo.web.dto;

import java.util.List;

public record AllocationResponse(
        PlanResponse plan,
        List<ItemResponse> items,
        List<PalletResponse> pallets,
        List<AisleCapacityResponse> capacity,
        RecommendationSummaryResponse recommendation
) {
}

