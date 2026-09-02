package com.wms.demo.recommendation;

import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.RecommendationMode;
import com.wms.demo.domain.Region;
import com.wms.demo.domain.WarehouseTopology;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecommendationEngineTest {
    private final RecommendationEngine engine = new RecommendationEngine();

    @Test
    void concentrationAndEfficiencyChooseDifferentAislesForTheCoreCase() {
        List<LocationSnapshot> locations = new ArrayList<>();
        locations.addAll(locations("A01", 10, 20));
        locations.addAll(locations("A02", 1, 6));
        List<PalletDemand> pallets = pallets(101, "CAB-A01", "SKU-A01");

        RecommendationResult concentration = recommend(pallets, locations, RecommendationMode.CONCENTRATION, Set.of());
        RecommendationResult efficiency = recommend(pallets, locations, RecommendationMode.EFFICIENCY, Set.of());

        assertThat(concentration.metrics().mixed()).isFalse();
        assertThat(concentration.metrics().aisles()).containsExactly("A01");
        assertThat(efficiency.metrics().mixed()).isFalse();
        assertThat(efficiency.metrics().aisles()).containsExactly("A02");
        assertThat(concentration.metrics().aisleSeconds()).isLessThan(efficiency.metrics().aisleSeconds());
        assertThat(efficiency.metrics().totalOperationSeconds()).isLessThan(concentration.metrics().totalOperationSeconds());
    }

    @Test
    void completeNoMixingPlanWinsOverACloserMixedPlan() {
        List<LocationSnapshot> locations = availableCodes(
                "X02-Y01-Z01", "X03-Y01-Z01",
                "X04-Y01-Z01", "X05-Y01-Z01",
                "X06-Y01-Z01", "X07-Y01-Z01");
        List<PalletDemand> pallets = List.of(
                new PalletDemand("p-a", "CAB-A", "SKU-A", "品项 A", 100),
                new PalletDemand("p-b", "CAB-B", "SKU-B", "品项 B", 100));

        RecommendationResult result = recommend(pallets, locations, RecommendationMode.CONCENTRATION, Set.of());

        assertThat(result.metrics().mixed()).isFalse();
        assertThat(result.metrics().aisles()).containsExactly("A01", "A02");
    }

    @Test
    void mixingIsOnlyOpenedWhenNoCompleteNoMixingPlanExists() {
        List<LocationSnapshot> locations = availableCodes("X02-Y01-Z01", "X03-Y01-Z01");
        List<PalletDemand> pallets = List.of(
                new PalletDemand("p-a", "CAB-A", "SKU-A", "品项 A", 100),
                new PalletDemand("p-b", "CAB-B", "SKU-B", "品项 B", 100));

        RecommendationResult result = recommend(pallets, locations, RecommendationMode.CONCENTRATION, Set.of());

        assertThat(result.metrics().mixed()).isTrue();
        assertThat(result.metrics().mixedGroupCount()).isEqualTo(1);
        assertThat(result.metrics().aisles()).containsExactly("A01");
    }

    @Test
    void differentSkusInOneCabinetStayInOneAisleWhenResourcesAllow() {
        List<LocationSnapshot> locations = availableCodes(
                "X02-Y01-Z01", "X03-Y01-Z01",
                "X02-Y01-Z02", "X03-Y01-Z02");
        List<PalletDemand> pallets = List.of(
                new PalletDemand("p-a", "CAB-A", "SKU-A", "品项 A", 100),
                new PalletDemand("p-b", "CAB-A", "SKU-B", "品项 B", 100));

        RecommendationResult result = recommend(pallets, locations, RecommendationMode.CONCENTRATION, Set.of());

        assertThat(result.metrics().mixed()).isFalse();
        assertThat(result.metrics().splitConcentrationUnitCount()).isZero();
        assertThat(result.metrics().crossAisleCabinetCount()).isZero();
        assertThat(result.metrics().aisles()).containsExactly("A01");
    }

    @Test
    void twentyPalletsUseTenCompleteDoubleGroups() {
        List<LocationSnapshot> locations = locations("A01", 1, 2).stream()
                .filter(location -> !location.xCode().equals("X01"))
                .toList();

        RecommendationResult result = recommend(pallets(20, "CAB-A", "SKU-A"), locations,
                RecommendationMode.CONCENTRATION, Set.of());

        assertThat(result.assignments()).hasSize(20);
        assertThat(result.metrics().mixed()).isFalse();
        assertThat(result.metrics().necessaryHalfGroupCount()).isZero();
    }

    @Test
    void sameUnitFormsCompleteDoubleGroupsAndOnlyOneNecessaryHalfFor101() {
        List<LocationSnapshot> locations = locations("A01", 1, 20).stream()
                .filter(location -> !location.xCode().equals("X01"))
                .toList();

        RecommendationResult result = recommend(pallets(101, "CAB-A", "SKU-A"), locations,
                RecommendationMode.CONCENTRATION, Set.of());

        assertThat(result.assignments()).hasSize(101);
        assertThat(result.metrics().mixed()).isFalse();
        assertThat(result.metrics().necessaryHalfGroupCount()).isEqualTo(1);
    }

    @Test
    void manualZoneIsAHardBoundary() {
        List<LocationSnapshot> locations = locations("A01", 1, 6);
        Set<String> allowed = locations.stream().filter(location -> location.yCode().compareTo("Y03") >= 0)
                .map(LocationSnapshot::code).collect(java.util.stream.Collectors.toSet());

        RecommendationResult result = recommend(pallets(12, "CAB-Z", "SKU-Z"), locations,
                RecommendationMode.EFFICIENCY, allowed);

        assertThat(result.assignments().values()).allMatch(allowed::contains);
    }

    @Test
    void physicallyUnreachableInnerLocationIsExcluded() {
        LocationSnapshot inner = new LocationSnapshot("X03-Y01-Z01", "X03", "A01", LocationSide.INNER,
                "X02", "Y01", "Z01", Region.FRONT, LocationStatus.AVAILABLE, false);
        LocationSnapshot outer = new LocationSnapshot("X02-Y01-Z01", "X02", "A01", LocationSide.OUTER,
                "X03", "Y01", "Z01", Region.FRONT, LocationStatus.OCCUPIED, false);

        assertThatThrownBy(() -> recommend(pallets(1, "CAB-X", "SKU-X"), List.of(inner, outer),
                RecommendationMode.CONCENTRATION, Set.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("可用物理库位不足");
    }

    private RecommendationResult recommend(List<PalletDemand> pallets, List<LocationSnapshot> locations,
                                           RecommendationMode mode, Set<String> allowed) {
        return engine.recommend(new RecommendationRequest(pallets, locations, allowed, mode, false));
    }

    private List<PalletDemand> pallets(int count, String cabinet, String sku) {
        List<PalletDemand> result = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            result.add(new PalletDemand("p-" + i, cabinet, sku, "测试品", 100));
        }
        return result;
    }

    private List<LocationSnapshot> locations(String aisle, int fromY, int toY) {
        return WarehouseTopology.allLocationSeeds().stream()
                .filter(location -> location.aisleCode().equals(aisle))
                .filter(location -> {
                    int y = Integer.parseInt(location.yCode().substring(1));
                    return y >= fromY && y <= toY;
                })
                .map(location -> new LocationSnapshot(location.code(), location.xCode(), location.aisleCode(),
                        location.side(), location.pairedXCode(), location.yCode(), location.zCode(), location.region(),
                        LocationStatus.AVAILABLE, false))
                .toList();
    }

    private List<LocationSnapshot> availableCodes(String... codes) {
        return java.util.Arrays.stream(codes)
                .map(code -> WarehouseTopology.allLocationSeeds().stream()
                        .filter(location -> location.code().equals(code))
                        .findFirst().orElseThrow())
                .map(location -> new LocationSnapshot(location.code(), location.xCode(), location.aisleCode(),
                        location.side(), location.pairedXCode(), location.yCode(), location.zCode(), location.region(),
                        LocationStatus.AVAILABLE, false))
                .toList();
    }
}
