package com.wms.demo.web.dto;

import com.wms.demo.domain.Region;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ZoneSelection(@NotBlank String aisleCode, @NotNull Region region) {
}

