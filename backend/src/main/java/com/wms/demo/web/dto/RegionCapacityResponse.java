package com.wms.demo.web.dto;

public record RegionCapacityResponse(
        String region,
        String regionLabel,
        int totalLocations,
        int occupiedLocations,
        int temporaryOccupiedLocations,
        int availableLocations,
        int singleEmptyLocations,
        int doubleEmptyGroups,
        int disabledLocations
) {
}
