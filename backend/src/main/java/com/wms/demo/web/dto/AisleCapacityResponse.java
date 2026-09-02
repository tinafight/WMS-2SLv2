package com.wms.demo.web.dto;

import java.util.List;

public record AisleCapacityResponse(String aisleCode, int operationSeconds, List<RegionCapacityResponse> regions) {
}

