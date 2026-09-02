package com.wms.demo.web.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ClearAllocationRequest(@NotEmpty List<String> palletIds) {
}

