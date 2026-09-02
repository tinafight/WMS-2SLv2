package com.wms.demo.web.dto;

import java.time.Instant;
import java.util.Map;

public record ApiErrorResponse(String code, String message, Map<String, Object> details, Instant timestamp) {
}

