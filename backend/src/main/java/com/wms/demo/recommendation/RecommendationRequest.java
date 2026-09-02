package com.wms.demo.recommendation;

import com.wms.demo.domain.RecommendationMode;

import java.util.List;
import java.util.Set;

public record RecommendationRequest(
        List<PalletDemand> pallets,
        List<LocationSnapshot> locations,
        Set<String> allowedLocationCodes,
        RecommendationMode mode,
        boolean allowMixing
) {
    public RecommendationRequest {
        pallets = List.copyOf(pallets);
        locations = List.copyOf(locations);
        allowedLocationCodes = Set.copyOf(allowedLocationCodes);
    }
}

