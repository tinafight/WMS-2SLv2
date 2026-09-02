package com.wms.demo.web.dto;

public record LocationOptionResponse(
        String code,
        String aisleCode,
        String region,
        String regionLabel,
        String xCode,
        String yCode,
        String zCode,
        String side
) {
}

