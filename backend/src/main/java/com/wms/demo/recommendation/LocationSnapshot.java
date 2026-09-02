package com.wms.demo.recommendation;

import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.Region;

public record LocationSnapshot(
        String code,
        String xCode,
        String aisleCode,
        LocationSide side,
        String pairedXCode,
        String yCode,
        String zCode,
        Region region,
        LocationStatus status,
        boolean reserved
) {
}

