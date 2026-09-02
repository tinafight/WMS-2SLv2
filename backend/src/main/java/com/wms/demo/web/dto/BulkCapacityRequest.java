package com.wms.demo.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record BulkCapacityRequest(@NotEmpty List<String> itemIds, @Min(1) int capacity) {
}

