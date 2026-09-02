package com.wms.demo.web.dto;

import java.util.List;

public record PlanListResponse(List<PlanResponse> items, long total) {
}

