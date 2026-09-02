package com.wms.demo.web.dto;

import java.util.List;

public record JobResponse(PlanResponse plan, List<ItemResponse> items, List<PalletResponse> pallets) {
}

