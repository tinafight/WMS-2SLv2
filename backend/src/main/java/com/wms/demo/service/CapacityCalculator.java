package com.wms.demo.service;

import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.persistence.entity.InboundPalletEntity;
import com.wms.demo.persistence.entity.WarehouseLocationEntity;
import com.wms.demo.web.dto.AisleCapacityResponse;
import com.wms.demo.web.dto.RegionCapacityResponse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CapacityCalculator {
    private CapacityCalculator() {
    }

    public static List<AisleCapacityResponse> calculate(List<WarehouseLocationEntity> locations,
                                                        List<InboundPalletEntity> pallets) {
        Set<String> reserved = pallets.stream()
                .map(InboundPalletEntity::getLocationCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(java.util.stream.Collectors.toSet());
        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(java.util.stream.Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        List<AisleCapacityResponse> result = new ArrayList<>();
        for (String aisle : List.of("A01", "A02", "A03", "A04")) {
            int operationSeconds = switch (aisle) {
                case "A01" -> 1;
                case "A02" -> 2;
                case "A03" -> 3;
                default -> 4;
            };
            List<RegionCapacityResponse> regions = new ArrayList<>();
            for (String region : List.of("FRONT", "MIDDLE", "BACK")) {
                List<WarehouseLocationEntity> area = locations.stream()
                        .filter(location -> location.getAisleCode().equals(aisle))
                        .filter(location -> location.getRegion().name().equals(region))
                        .sorted(Comparator.comparing(WarehouseLocationEntity::getCode))
                        .toList();
                int available = (int) area.stream().filter(location -> location.getStatus() == LocationStatus.AVAILABLE)
                        .filter(location -> !reserved.contains(location.getCode())).count();
                int occupied = (int) area.stream().filter(location -> location.getStatus() == LocationStatus.OCCUPIED).count();
                int temporaryOccupied = (int) area.stream().filter(location -> reserved.contains(location.getCode())).count();
                int disabled = (int) area.stream().filter(location -> location.getStatus() == LocationStatus.DISABLED).count();
                int doubleEmpty = 0;
                int singleEmpty = 0;
                Set<String> countedGroups = new HashSet<>();
                for (WarehouseLocationEntity location : area) {
                    if (location.getPairedXCode() == null) {
                        if (location.getStatus() == LocationStatus.AVAILABLE && !reserved.contains(location.getCode())) {
                            singleEmpty++;
                        }
                        continue;
                    }
                    String partnerCode = location.getPairedXCode() + "-" + location.getYCode() + "-" + location.getZCode();
                    String groupKey = location.getCode().compareTo(partnerCode) < 0
                            ? location.getCode() + "|" + partnerCode : partnerCode + "|" + location.getCode();
                    if (!countedGroups.add(groupKey)) continue;
                    WarehouseLocationEntity partner = byCode.get(partnerCode);
                    boolean innerAndOuterAvailable = location.getStatus() == LocationStatus.AVAILABLE
                            && partner != null && partner.getStatus() == LocationStatus.AVAILABLE
                            && !reserved.contains(location.getCode()) && !reserved.contains(partner.getCode());
                    if (innerAndOuterAvailable) {
                        doubleEmpty++;
                        continue;
                    }
                    int reachableEmpty = 0;
                    if (isReachable(location, partner, reserved)) reachableEmpty++;
                    if (partner != null && isReachable(partner, location, reserved)) reachableEmpty++;
                    if (reachableEmpty == 1) singleEmpty += 1;
                }
                regions.add(new RegionCapacityResponse(
                        region,
                        switch (region) {
                            case "FRONT" -> "前区";
                            case "MIDDLE" -> "中区";
                            default -> "后区";
                        },
                        area.size(), occupied, temporaryOccupied, available, singleEmpty, doubleEmpty, disabled));
            }
            result.add(new AisleCapacityResponse(aisle, operationSeconds, regions));
        }
        return result;
    }

    public static int countAvailable(List<WarehouseLocationEntity> locations,
                                     List<InboundPalletEntity> pallets,
                                     Set<String> allowedCodes) {
        Set<String> reserved = pallets.stream().map(InboundPalletEntity::getLocationCode)
                .filter(code -> code != null && !code.isBlank()).collect(HashSet::new, Set::add, Set::addAll);
        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(java.util.stream.Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        int count = 0;
        for (WarehouseLocationEntity location : locations) {
            if (!allowedCodes.contains(location.getCode()) || location.getStatus() != LocationStatus.AVAILABLE
                    || reserved.contains(location.getCode())) continue;
            WarehouseLocationEntity partner = location.getPairedXCode() == null ? null
                    : byCode.get(location.getPairedXCode() + "-" + location.getYCode() + "-" + location.getZCode());
            if (isReachable(location, partner, reserved)) count++;
        }
        return count;
    }

    public static boolean isReachable(WarehouseLocationEntity location, WarehouseLocationEntity partner,
                                      Set<String> reserved) {
        if (location.getStatus() != LocationStatus.AVAILABLE || reserved.contains(location.getCode())) return false;
        if (location.getSide() != LocationSide.INNER || partner == null) return true;
        return partner.getStatus() == LocationStatus.AVAILABLE && !reserved.contains(partner.getCode());
    }
}
