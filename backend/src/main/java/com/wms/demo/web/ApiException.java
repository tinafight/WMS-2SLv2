package com.wms.demo.web;

import java.util.Map;

public class ApiException extends RuntimeException {
    private final String code;
    private final int status;
    private final Map<String, Object> details;

    public ApiException(String code, int status, String message) {
        this(code, status, message, Map.of());
    }

    public ApiException(String code, int status, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.status = status;
        this.details = details == null ? Map.of() : Map.copyOf(details);
    }

    public String getCode() {
        return code;
    }

    public int getStatus() {
        return status;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}

