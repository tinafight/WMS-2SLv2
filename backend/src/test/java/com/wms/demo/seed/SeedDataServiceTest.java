package com.wms.demo.seed;

import com.wms.demo.domain.LocationStatus;
import com.wms.demo.persistence.entity.WarehouseLocationEntity;
import com.wms.demo.persistence.repository.InboundItemRepository;
import com.wms.demo.persistence.repository.InboundPalletRepository;
import com.wms.demo.persistence.repository.InboundPlanRepository;
import com.wms.demo.persistence.repository.InventoryRecordRepository;
import com.wms.demo.persistence.repository.RecommendationSnapshotRepository;
import com.wms.demo.persistence.repository.WarehouseLocationRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class SeedDataServiceTest {
    @Test
    void buildsTheDocumentedTopologyAndFixedState() {
        SeedDataService service = new SeedDataService(
                mock(WarehouseLocationRepository.class), mock(InboundPlanRepository.class),
                mock(InboundItemRepository.class), mock(InboundPalletRepository.class),
                mock(InventoryRecordRepository.class), mock(RecommendationSnapshotRepository.class), false);

        List<WarehouseLocationEntity> locations = service.buildLocations();

        assertThat(locations).hasSize(1400);
        assertThat(locations).filteredOn(location -> location.getStatus() == LocationStatus.OCCUPIED).hasSize(560);
        assertThat(locations).filteredOn(location -> location.getStatus() == LocationStatus.DISABLED).hasSize(140);
        assertThat(locations).filteredOn(location -> location.getStatus() == LocationStatus.AVAILABLE).hasSize(700);
        assertThat(locations.stream().filter(location -> location.getAisleCode().equals("A01")).count()).isEqualTo(300);
        assertThat(locations.stream().filter(location -> location.getAisleCode().equals("A02")).count()).isEqualTo(400);
        assertThat(locations.stream().filter(location -> location.getAisleCode().equals("A03")).count()).isEqualTo(400);
        assertThat(locations.stream().filter(location -> location.getAisleCode().equals("A04")).count()).isEqualTo(300);

        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        assertThat(byCode.get("X03-Y01-Z01").getPairedXCode()).isEqualTo("X02");
        assertThat(byCode.get("X02-Y01-Z01").getSide().name()).isEqualTo("OUTER");
        assertThat(byCode.get("X04-Y01-Z01").getSide().name()).isEqualTo("INNER");
        assertThat(byCode.get("X14-Y01-Z01").getPairedXCode()).isNull();
        assertThat(availableByY(locations, "A01")).isEqualTo("0,0,0,5,5,10,5,5,5,10,10,10,10,10,10,10,10,10,10,10");
        assertThat(availableByY(locations, "A02")).isEqualTo("20,20,15,15,10,10,15,15,10,10,10,10,10,10,10,10,5,5,0,0");

        Map<String, Long> singleEmptyByAisle = singleEmptyByAisle(locations, byCode);
        assertThat(singleEmptyByAisle.getOrDefault("A01", 0L)).isEqualTo(78L);
        assertThat(singleEmptyByAisle.getOrDefault("A02", 0L)).isEqualTo(21L);
        assertThat(singleEmptyByAisle.getOrDefault("A03", 0L)).isEqualTo(28L);
        assertThat(singleEmptyByAisle.getOrDefault("A04", 0L)).isEqualTo(93L);
        assertThat(innerEmptyWithOccupiedOuter(locations, byCode)).isEqualTo(40L);
    }

    private String availableByY(List<WarehouseLocationEntity> locations, String aisle) {
        return IntStream.rangeClosed(1, 20).mapToObj(y -> String.valueOf(locations.stream()
                .filter(location -> location.getAisleCode().equals(aisle))
                .filter(location -> Integer.parseInt(location.getYCode().substring(1)) == y)
                .filter(location -> location.getStatus() == LocationStatus.AVAILABLE).count()))
                .collect(Collectors.joining(","));
    }

    private Map<String, Long> singleEmptyByAisle(List<WarehouseLocationEntity> locations,
                                                  Map<String, WarehouseLocationEntity> byCode) {
        Map<String, Long> result = new java.util.HashMap<>();
        locations.stream()
                .filter(location -> location.getPairedXCode() == null && location.getStatus() == LocationStatus.AVAILABLE)
                .forEach(location -> result.merge(location.getAisleCode(), 1L, Long::sum));
        locations.stream()
                .filter(location -> location.getSide().name().equals("INNER"))
                .forEach(inner -> {
                    WarehouseLocationEntity outer = byCode.get(inner.getPairedXCode() + "-"
                            + inner.getYCode() + "-" + inner.getZCode());
                    if (inner.getStatus() == LocationStatus.OCCUPIED
                            && outer != null && outer.getStatus() == LocationStatus.AVAILABLE) {
                        result.merge(inner.getAisleCode(), 1L, Long::sum);
                    }
                });
        return result;
    }

    private long innerEmptyWithOccupiedOuter(List<WarehouseLocationEntity> locations,
                                              Map<String, WarehouseLocationEntity> byCode) {
        return locations.stream()
                .filter(location -> location.getSide().name().equals("INNER")
                        && location.getStatus() == LocationStatus.AVAILABLE)
                .map(location -> byCode.get(location.getPairedXCode() + "-"
                        + location.getYCode() + "-" + location.getZCode()))
                .filter(outer -> outer != null && outer.getStatus() == LocationStatus.OCCUPIED)
                .count();
    }
}
