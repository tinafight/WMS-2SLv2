package com.wms.demo.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WarehouseTopology {
    public record XDefinition(String code, String aisleCode, LocationSide side, String pairedXCode) {
    }

    public record AisleDefinition(String code, int operationSeconds, int xCount, int totalLocations) {
    }

    private static final List<XDefinition> X_DEFINITIONS = List.of(
            new XDefinition("X01", "A01", LocationSide.OUTER, null),
            new XDefinition("X02", "A01", LocationSide.OUTER, "X03"),
            new XDefinition("X03", "A01", LocationSide.INNER, "X02"),
            new XDefinition("X04", "A02", LocationSide.INNER, "X05"),
            new XDefinition("X05", "A02", LocationSide.OUTER, "X04"),
            new XDefinition("X06", "A02", LocationSide.OUTER, "X07"),
            new XDefinition("X07", "A02", LocationSide.INNER, "X06"),
            new XDefinition("X08", "A03", LocationSide.INNER, "X09"),
            new XDefinition("X09", "A03", LocationSide.OUTER, "X08"),
            new XDefinition("X10", "A03", LocationSide.OUTER, "X11"),
            new XDefinition("X11", "A03", LocationSide.INNER, "X10"),
            new XDefinition("X12", "A04", LocationSide.INNER, "X13"),
            new XDefinition("X13", "A04", LocationSide.OUTER, "X12"),
            new XDefinition("X14", "A04", LocationSide.OUTER, null)
    );

    private static final Map<String, AisleDefinition> AISLES = Map.of(
            "A01", new AisleDefinition("A01", 1, 3, 300),
            "A02", new AisleDefinition("A02", 2, 4, 400),
            "A03", new AisleDefinition("A03", 3, 4, 400),
            "A04", new AisleDefinition("A04", 4, 3, 300)
    );

    private WarehouseTopology() {
    }

    public static List<XDefinition> xDefinitions() {
        return X_DEFINITIONS;
    }

    public static Map<String, AisleDefinition> aisleDefinitions() {
        return new LinkedHashMap<>(AISLES);
    }

    public static XDefinition xDefinition(String code) {
        return X_DEFINITIONS.stream()
                .filter(definition -> definition.code().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知 X 轴: " + code));
    }

    public static Region regionForY(int y) {
        if (y <= 6) {
            return Region.FRONT;
        }
        if (y <= 12) {
            return Region.MIDDLE;
        }
        return Region.BACK;
    }

    public static int yOperationSeconds(String yCode) {
        return Integer.parseInt(yCode.substring(1));
    }

    public static int zPriority(String zCode) {
        return Integer.parseInt(zCode.substring(1));
    }

    public static List<LocationSeed> allLocationSeeds() {
        List<LocationSeed> result = new ArrayList<>(1400);
        for (XDefinition x : X_DEFINITIONS) {
            for (int y = 1; y <= 20; y++) {
                for (int z = 1; z <= 5; z++) {
                    String yCode = String.format("Y%02d", y);
                    String zCode = String.format("Z%02d", z);
                    result.add(new LocationSeed(
                            x.code() + "-" + yCode + "-" + zCode,
                            x.code(),
                            x.aisleCode(),
                            x.side(),
                            x.pairedXCode(),
                            yCode,
                            zCode,
                            regionForY(y)
                    ));
                }
            }
        }
        result.sort(Comparator.comparing(LocationSeed::code));
        return result;
    }

    public record LocationSeed(String code, String xCode, String aisleCode, LocationSide side,
                               String pairedXCode, String yCode, String zCode, Region region) {
    }
}

