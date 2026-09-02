package com.wms.demo.web.dto;

import jakarta.validation.constraints.NotBlank;

public record LocationUpdateRequest(@NotBlank String locationCode, boolean confirmMix) {
}

