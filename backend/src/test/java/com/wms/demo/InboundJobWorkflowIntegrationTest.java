package com.wms.demo;

import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.PlanStatus;
import com.wms.demo.domain.RecommendationMode;
import com.wms.demo.domain.Region;
import com.wms.demo.persistence.repository.InboundPalletRepository;
import com.wms.demo.persistence.repository.InboundPlanRepository;
import com.wms.demo.persistence.repository.WarehouseLocationRepository;
import com.wms.demo.seed.SeedDataService;
import com.wms.demo.service.InboundJobService;
import com.wms.demo.web.ApiException;
import com.wms.demo.web.dto.AllocationResponse;
import com.wms.demo.web.dto.BulkCapacityRequest;
import com.wms.demo.web.dto.CapacityUpdateRequest;
import com.wms.demo.web.dto.ClearAllocationRequest;
import com.wms.demo.web.dto.JobResponse;
import com.wms.demo.web.dto.LocationOptionResponse;
import com.wms.demo.web.dto.LocationUpdateRequest;
import com.wms.demo.web.dto.RecommendRequest;
import com.wms.demo.web.dto.ZoneRecommendRequest;
import com.wms.demo.web.dto.ZoneSelection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class InboundJobWorkflowIntegrationTest {
    @Autowired
    private SeedDataService seedDataService;

    @Autowired
    private InboundJobService inboundJobService;

    @Autowired
    private InboundPalletRepository palletRepository;

    @Autowired
    private InboundPlanRepository planRepository;

    @Autowired
    private WarehouseLocationRepository locationRepository;

    @BeforeEach
    void resetDemoData() {
        seedDataService.resetAndSeed();
    }

    @Test
    void generatesUniquePalletsRecommendsAndCompletesAPlan() {
        inboundJobService.startPlan("plan-001");
        JobResponse job = inboundJobService.generatePallets("plan-001");

        assertThat(job.pallets()).hasSize(101);
        assertThat(job.pallets().stream().map(value -> value.palletNo()).toList())
                .doesNotHaveDuplicates();

        AllocationResponse allocation = inboundJobService.recommend("plan-001",
                new RecommendRequest(RecommendationMode.CONCENTRATION, false));

        assertThat(allocation.pallets()).hasSize(101);
        assertThat(allocation.pallets()).allMatch(value -> value.locationCode() != null);
        assertThat(allocation.pallets().stream().map(value -> value.locationCode()).toList())
                .doesNotHaveDuplicates();
        assertThat(allocation.recommendation()).isNotNull();

        assertThat(inboundJobService.complete("plan-001").status()).isEqualTo(PlanStatus.COMPLETED);
        assertThat(planRepository.findById("plan-001").orElseThrow().getStatus())
                .isEqualTo(PlanStatus.COMPLETED);
        assertThat(palletRepository.findAllByPlanIdOrderByPalletNoAsc("plan-001"))
                .allMatch(value -> value.getLocationCode() != null);
        assertThat(locationRepository.findAllByOrderByCodeAsc())
                .filteredOn(value -> value.getStatus() == LocationStatus.OCCUPIED)
                .hasSize(661);
    }

    @Test
    void bulkCapacityRegeneratesOnlyTheSelectedItems() {
        inboundJobService.startPlan("plan-016");
        JobResponse initial = inboundJobService.getJob("plan-016");

        JobResponse updated = inboundJobService.bulkUpdateCapacity("plan-016",
                new BulkCapacityRequest(initial.items().subList(0, 2).stream().map(value -> value.id()).toList(), 200));

        assertThat(updated.pallets()).isEmpty();
        assertThat(updated.items().get(0).maxPalletCapacity()).isEqualTo(200);
        assertThat(updated.items().get(0).estimatedPalletCount()).isEqualTo(5);
        assertThat(updated.items().get(1).maxPalletCapacity()).isEqualTo(200);
        assertThat(updated.items().get(1).estimatedPalletCount()).isEqualTo(7);
        assertThat(updated.items().get(2).maxPalletCapacity()).isEqualTo(125);
        assertThat(updated.items().get(2).estimatedPalletCount()).isEqualTo(15);

        assertThat(inboundJobService.generatePallets("plan-016").pallets()).hasSize(50);
    }

    @Test
    void singleItemCapacityUpdateLeavesOtherItemsAvailableForBulkSync() {
        inboundJobService.startPlan("plan-016");
        JobResponse initial = inboundJobService.getJob("plan-016");
        String itemId = initial.items().get(0).id();
        int untouchedCapacity = initial.items().get(1).maxPalletCapacity();

        JobResponse updated = inboundJobService.updateCapacity("plan-016", itemId,
                new CapacityUpdateRequest(250));

        assertThat(updated.pallets()).isEmpty();
        assertThat(updated.items().get(0).maxPalletCapacity()).isEqualTo(250);
        assertThat(updated.items().get(0).estimatedPalletCount()).isEqualTo(4);
        assertThat(updated.items().get(1).maxPalletCapacity()).isEqualTo(untouchedCapacity);

        JobResponse bulkUpdated = inboundJobService.bulkUpdateCapacity("plan-016",
                new BulkCapacityRequest(List.of(initial.items().get(1).id()), 300));

        assertThat(bulkUpdated.items().get(0).maxPalletCapacity()).isEqualTo(250);
        assertThat(bulkUpdated.items().get(1).maxPalletCapacity()).isEqualTo(300);
    }

    @Test
    void clearReleasesSelectedLocationsAndLocationSearchReturnsThem() {
        inboundJobService.startPlan("plan-001");
        inboundJobService.generatePallets("plan-001");
        AllocationResponse allocated = inboundJobService.recommend("plan-001",
                new RecommendRequest(RecommendationMode.CONCENTRATION, false));
        String palletId = allocated.pallets().get(0).id();
        String releasedCode = allocated.pallets().get(0).locationCode();

        AllocationResponse cleared = inboundJobService.clearAllocations("plan-001",
                new ClearAllocationRequest(java.util.List.of(palletId)));

        assertThat(cleared.pallets().stream().filter(value -> value.id().equals(palletId)).findFirst().orElseThrow().locationCode())
                .isNull();
        assertThat(cleared.pallets()).filteredOn(value -> value.locationCode() != null).hasSize(100);
        assertThat(inboundJobService.locationOptions("plan-001", releasedCode))
                .extracting(LocationOptionResponse::code)
                .contains(releasedCode);
    }

    @Test
    void manualPairSelectionAllowsConfirmationBeforeCreatingMixedGroup() {
        inboundJobService.startPlan("plan-002");
        JobResponse job = inboundJobService.generatePallets("plan-002");
        List<LocationOptionResponse> options = inboundJobService.locationOptions("plan-002", null);
        LocationOptionResponse outer = options.stream()
                .filter(value -> value.xCode().equals("X02"))
                .filter(value -> options.stream().anyMatch(candidate -> candidate.xCode().equals("X03")
                        && candidate.code().substring(3).equals(value.code().substring(3))))
                .findFirst().orElseThrow();
        String innerCode = "X03" + outer.code().substring(3);
        LocationOptionResponse inner = options.stream().filter(value -> value.code().equals(innerCode)).findFirst().orElseThrow();
        var firstPallet = job.pallets().get(0);
        var secondPallet = job.pallets().stream()
                .filter(value -> !value.itemId().equals(firstPallet.itemId()))
                .findFirst().orElseThrow();

        AllocationResponse afterOuter = inboundJobService.updateLocation("plan-002", firstPallet.id(),
                new LocationUpdateRequest(outer.code(), false));

        assertThat(afterOuter.pallets()).filteredOn(value -> value.id().equals(firstPallet.id()))
                .singleElement().extracting(value -> value.locationCode()).isEqualTo(outer.code());
        assertThat(firstPallet.sku()).isNotEqualTo(secondPallet.sku());

        assertThatThrownBy(() -> inboundJobService.updateLocation("plan-002", secondPallet.id(),
                new LocationUpdateRequest(inner.code(), false)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("混放")
                .extracting("code")
                .isEqualTo("MIXING_CONFIRMATION_REQUIRED");

        AllocationResponse confirmed = inboundJobService.updateLocation("plan-002", secondPallet.id(),
                new LocationUpdateRequest(inner.code(), true));
        assertThat(confirmed.pallets()).filteredOn(value -> value.locationCode() != null).hasSize(2);
    }

    @Test
    void repeatedZoneRecommendationsConsumeThePreviousTemporaryLocations() {
        inboundJobService.startPlan("plan-016");
        JobResponse job = inboundJobService.generatePallets("plan-016");
        String firstItemId = job.items().get(0).id();
        String secondItemId = job.items().get(1).id();

        AllocationResponse first = inboundJobService.zoneRecommend("plan-016",
                new ZoneRecommendRequest(List.of(firstItemId), List.of(new ZoneSelection("A01", Region.FRONT)),
                        RecommendationMode.CONCENTRATION));
        assertThat(first.pallets()).filteredOn(value -> value.itemId().equals(firstItemId))
                .hasSize(20).allMatch(value -> y(value.locationCode()) <= 6);

        AllocationResponse second = inboundJobService.zoneRecommend("plan-016",
                new ZoneRecommendRequest(List.of(secondItemId), List.of(new ZoneSelection("A01", Region.MIDDLE)),
                        RecommendationMode.EFFICIENCY));
        assertThat(second.pallets()).filteredOn(value -> value.itemId().equals(firstItemId))
                .hasSize(20).allMatch(value -> y(value.locationCode()) <= 6);
        assertThat(second.pallets()).filteredOn(value -> value.itemId().equals(secondItemId))
                .hasSize(17).allMatch(value -> y(value.locationCode()) >= 7 && y(value.locationCode()) <= 12);
    }

    @Test
    void zoneRecommendationRejectsARegionWithInsufficientPhysicalCapacity() {
        inboundJobService.startPlan("plan-016");
        JobResponse job = inboundJobService.generatePallets("plan-016");

        assertThatThrownBy(() -> inboundJobService.zoneRecommend("plan-016",
                new ZoneRecommendRequest(List.of(job.items().get(3).id()),
                        List.of(new ZoneSelection("A01", Region.FRONT)), RecommendationMode.CONCENTRATION)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("可用货位不足")
                .extracting("code")
                .isEqualTo("ZONE_CAPACITY_INSUFFICIENT");
    }

    private int y(String locationCode) {
        return Integer.parseInt(locationCode.substring(5, 7));
    }
}
