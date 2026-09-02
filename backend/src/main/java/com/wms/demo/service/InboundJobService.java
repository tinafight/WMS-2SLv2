package com.wms.demo.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.PlanStatus;
import com.wms.demo.domain.RecommendationMode;
import com.wms.demo.recommendation.LocationSnapshot;
import com.wms.demo.recommendation.PalletDemand;
import com.wms.demo.recommendation.RecommendationEngine;
import com.wms.demo.recommendation.RecommendationMetrics;
import com.wms.demo.recommendation.RecommendationRequest;
import com.wms.demo.recommendation.RecommendationResult;
import com.wms.demo.persistence.entity.InboundItemEntity;
import com.wms.demo.persistence.entity.InboundPalletEntity;
import com.wms.demo.persistence.entity.InboundPlanEntity;
import com.wms.demo.persistence.entity.InventoryRecordEntity;
import com.wms.demo.persistence.entity.RecommendationSnapshotEntity;
import com.wms.demo.persistence.entity.WarehouseLocationEntity;
import com.wms.demo.persistence.repository.InboundItemRepository;
import com.wms.demo.persistence.repository.InboundPalletRepository;
import com.wms.demo.persistence.repository.InboundPlanRepository;
import com.wms.demo.persistence.repository.InventoryRecordRepository;
import com.wms.demo.persistence.repository.RecommendationSnapshotRepository;
import com.wms.demo.persistence.repository.WarehouseLocationRepository;
import com.wms.demo.web.ApiException;
import com.wms.demo.web.dto.AisleCapacityResponse;
import com.wms.demo.web.dto.AllocationResponse;
import com.wms.demo.web.dto.BulkCapacityRequest;
import com.wms.demo.web.dto.CapacityUpdateRequest;
import com.wms.demo.web.dto.ClearAllocationRequest;
import com.wms.demo.web.dto.ItemResponse;
import com.wms.demo.web.dto.JobResponse;
import com.wms.demo.web.dto.LocationOptionResponse;
import com.wms.demo.web.dto.LocationUpdateRequest;
import com.wms.demo.web.dto.PalletResponse;
import com.wms.demo.web.dto.PlanListResponse;
import com.wms.demo.web.dto.PlanResponse;
import com.wms.demo.web.dto.RecommendRequest;
import com.wms.demo.web.dto.RecommendationSummaryResponse;
import com.wms.demo.web.dto.ZoneRecommendRequest;
import com.wms.demo.web.dto.ZoneSelection;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class InboundJobService {
    private final InboundPlanRepository planRepository;
    private final InboundItemRepository itemRepository;
    private final InboundPalletRepository palletRepository;
    private final InventoryRecordRepository inventoryRepository;
    private final RecommendationSnapshotRepository snapshotRepository;
    private final WarehouseLocationRepository locationRepository;
    private final ObjectMapper objectMapper;
    private final RecommendationEngine recommendationEngine = new RecommendationEngine();

    public InboundJobService(InboundPlanRepository planRepository,
                             InboundItemRepository itemRepository,
                             InboundPalletRepository palletRepository,
                             InventoryRecordRepository inventoryRepository,
                             RecommendationSnapshotRepository snapshotRepository,
                             WarehouseLocationRepository locationRepository,
                             ObjectMapper objectMapper) {
        this.planRepository = planRepository;
        this.itemRepository = itemRepository;
        this.palletRepository = palletRepository;
        this.inventoryRepository = inventoryRepository;
        this.snapshotRepository = snapshotRepository;
        this.locationRepository = locationRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PlanListResponse listPlans(String planNo, PlanStatus status, String owner) {
        List<InboundPlanEntity> plans = planRepository.findAll(Sort.by(Sort.Direction.ASC, "planNo"));
        List<PlanResponse> filtered = plans.stream()
                .filter(plan -> planNo == null || planNo.isBlank() || plan.getPlanNo().toLowerCase().contains(planNo.toLowerCase()))
                .filter(plan -> status == null || plan.getStatus() == status)
                .filter(plan -> owner == null || owner.isBlank() || plan.getCargoOwner().contains(owner))
                .map(this::toPlanResponse)
                .toList();
        return new PlanListResponse(filtered, filtered.size());
    }

    @Transactional
    public PlanResponse startPlan(String planId) {
        InboundPlanEntity plan = plan(planId);
        if (plan.getStatus() == PlanStatus.COMPLETED) {
            throw new ApiException("PLAN_COMPLETED", 409, "该入库单已经完成作业");
        }
        if (plan.getStatus() == PlanStatus.RESERVATION_COMPLETED) {
            plan.start(LocalDateTime.now());
            planRepository.save(plan);
        }
        return toPlanResponse(plan);
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(String planId) {
        InboundPlanEntity plan = plan(planId);
        return new JobResponse(toPlanResponse(plan), itemResponses(planId), palletResponses(planId));
    }

    @Transactional
    public JobResponse bulkUpdateCapacity(String planId, BulkCapacityRequest request) {
        InboundPlanEntity plan = activePlan(planId);
        List<InboundItemEntity> items = itemRepository.findAllByPlanIdOrderByIdAsc(planId);
        Set<String> itemIds = items.stream().map(InboundItemEntity::getId).collect(Collectors.toSet());
        if (!itemIds.containsAll(request.itemIds())) {
            throw new ApiException("ITEM_NOT_IN_PLAN", 422, "所选品项不属于当前入库作业");
        }
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        if (pallets.stream().anyMatch(pallet -> pallet.getLocationCode() != null)) {
            throw new ApiException("ALLOCATION_EXISTS", 409, "已有临时库位，请先清除库位后再同步承载上限");
        }
        items.stream().filter(item -> request.itemIds().contains(item.getId()))
                .forEach(item -> item.setMaxPalletCapacity(request.capacity()));
        itemRepository.saveAll(items);
        if (!pallets.isEmpty()) palletRepository.deleteAll(pallets);
        return getJob(planId);
    }

    @Transactional
    public JobResponse updateCapacity(String planId, String itemId, CapacityUpdateRequest request) {
        activePlan(planId);
        InboundItemEntity item = itemRepository.findById(itemId)
                .filter(value -> planId.equals(value.getPlanId()))
                .orElseThrow(() -> new ApiException("ITEM_NOT_IN_PLAN", 422, "所选品项不属于当前入库作业"));
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        if (pallets.stream().anyMatch(pallet -> pallet.getLocationCode() != null)) {
            throw new ApiException("ALLOCATION_EXISTS", 409, "已有临时库位，请先清除库位后再修改承载上限");
        }
        item.setMaxPalletCapacity(request.capacity());
        itemRepository.save(item);
        if (!pallets.isEmpty()) palletRepository.deleteAll(pallets);
        return getJob(planId);
    }

    @Transactional
    public JobResponse generatePallets(String planId) {
        activePlan(planId);
        List<InboundPalletEntity> existing = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        if (existing.stream().anyMatch(pallet -> pallet.getLocationCode() != null)) {
            throw new ApiException("ALLOCATION_EXISTS", 409, "已有临时库位，请先清除后再重新生成托盘");
        }
        if (!existing.isEmpty()) palletRepository.deleteAll(existing);
        List<InboundItemEntity> items = itemRepository.findAllByPlanIdOrderByIdAsc(planId);
        List<InboundPalletEntity> pallets = new ArrayList<>();
        int index = 1;
        String planNo = plan(planId).getPlanNo();
        for (InboundItemEntity item : items) {
            int remaining = item.getQuantity();
            while (remaining > 0) {
                int quantity = Math.min(remaining, item.getMaxPalletCapacity());
                String suffix = String.format("P%03d", index);
                pallets.add(new InboundPalletEntity(
                        "pallet-" + planId + "-" + index,
                        planId,
                        item.getId(),
                        planNo + "-" + suffix,
                        item.getCabinetNo(), item.getSku(), item.getProductName(), quantity));
                remaining -= quantity;
                index++;
            }
        }
        palletRepository.saveAll(pallets);
        return getJob(planId);
    }

    @Transactional(readOnly = true)
    public AllocationResponse getAllocation(String planId) {
        InboundPlanEntity plan = plan(planId);
        List<InboundItemEntity> items = itemRepository.findAllByPlanIdOrderByIdAsc(planId);
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        List<WarehouseLocationEntity> locations = locationRepository.findAllByOrderByCodeAsc();
        RecommendationSummaryResponse recommendation = snapshotRepository.findById(planId)
                .map(this::readSnapshot)
                .orElse(null);
        return new AllocationResponse(toPlanResponse(plan), itemResponses(items), palletResponses(pallets),
                CapacityCalculator.calculate(locations, pallets), recommendation);
    }

    @Transactional
    public AllocationResponse recommend(String planId, RecommendRequest request) {
        activePlan(planId);
        List<InboundPalletEntity> current = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        requirePallets(current);
        if (current.stream().anyMatch(pallet -> pallet.getLocationCode() != null) && !request.overwrite()) {
            throw new ApiException("ALLOCATION_EXISTS", 409, "当前作业已有临时库位，确认后才会覆盖重算");
        }
        current.forEach(InboundPalletEntity::clearLocation);
        return applyRecommendation(planId, current, request.mode(), Set.of(), false);
    }

    @Transactional
    public AllocationResponse zoneRecommend(String planId, ZoneRecommendRequest request) {
        activePlan(planId);
        List<InboundPalletEntity> allPallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        requirePallets(allPallets);
        Set<String> itemIds = new HashSet<>(request.itemIds());
        List<InboundPalletEntity> pending = allPallets.stream()
                .filter(pallet -> itemIds.contains(pallet.getItemId()))
                .filter(pallet -> pallet.getLocationCode() == null)
                .toList();
        if (pending.isEmpty()) {
            throw new ApiException("NO_PENDING_PALLETS", 422, "所选品项没有尚未分配的托盘");
        }
        List<WarehouseLocationEntity> locations = locationRepository.findAllByOrderByCodeAsc();
        Set<String> allowedCodes = locations.stream()
                .filter(location -> request.zones().stream().anyMatch(zone -> zone.aisleCode().equals(location.getAisleCode())
                        && zone.region().name().equals(location.getRegion().name())))
                .map(WarehouseLocationEntity::getCode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        int available = CapacityCalculator.countAvailable(locations, allPallets, allowedCodes);
        if (available < pending.size()) {
            throw new ApiException("ZONE_CAPACITY_INSUFFICIENT", 422, "所选区域可用货位不足，请扩大划区范围",
                    Map.of("requested", pending.size(), "available", available));
        }
        return applyRecommendation(planId, pending, request.mode(), allowedCodes, true);
    }

    @Transactional(readOnly = true)
    public List<LocationOptionResponse> locationOptions(String planId, String query) {
        activePlan(planId);
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        Set<String> reserved = pallets.stream().map(InboundPalletEntity::getLocationCode)
                .filter(code -> code != null && !code.isBlank()).collect(Collectors.toSet());
        Map<String, WarehouseLocationEntity> byCode = locationRepository.findAllByOrderByCodeAsc().stream()
                .collect(Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        return byCode.values().stream()
                .filter(location -> location.getStatus() == LocationStatus.AVAILABLE && !reserved.contains(location.getCode()))
                .filter(location -> isReachableForManualSelection(location, byCode, reserved))
                .filter(location -> query == null || query.isBlank() || location.getCode().toLowerCase().contains(query.toLowerCase())
                        || location.getAisleCode().toLowerCase().contains(query.toLowerCase())
                        || location.getXCode().toLowerCase().contains(query.toLowerCase()))
                .map(location -> new LocationOptionResponse(location.getCode(), location.getAisleCode(),
                        location.getRegion().name(), location.getRegion().getLabel(), location.getXCode(),
                        location.getYCode(), location.getZCode(), location.getSide().name()))
                .toList();
    }

    @Transactional
    public AllocationResponse clearAllocations(String planId, ClearAllocationRequest request) {
        activePlan(planId);
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        pallets.stream().filter(pallet -> request.palletIds().contains(pallet.getId()))
                .forEach(InboundPalletEntity::clearLocation);
        palletRepository.saveAll(pallets);
        return getAllocation(planId);
    }

    @Transactional
    public AllocationResponse updateLocation(String planId, String palletId, LocationUpdateRequest request) {
        activePlan(planId);
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        InboundPalletEntity pallet = pallets.stream().filter(value -> value.getId().equals(palletId)).findFirst()
                .orElseThrow(() -> new ApiException("PALLET_NOT_FOUND", 404, "托盘不存在"));
        Set<String> reservedByOther = pallets.stream()
                .filter(value -> !value.getId().equals(palletId))
                .map(InboundPalletEntity::getLocationCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toSet());
        Map<String, WarehouseLocationEntity> byCode = locationRepository.findAllByOrderByCodeAsc().stream()
                .collect(Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        WarehouseLocationEntity target = byCode.get(request.locationCode());
        if (target == null || target.getStatus() != LocationStatus.AVAILABLE) {
            throw new ApiException("LOCATION_NOT_AVAILABLE", 422, "目标库位当前不是可用空位");
        }
        if (reservedByOther.contains(target.getCode())
                || !isReachableForManualSelection(target, byCode, reservedByOther)) {
            throw new ApiException("LOCATION_NOT_AVAILABLE", 422, "目标库位已被占用或当前物理不可达");
        }
        if (createsMixing(target, byCode, pallets, pallet)) {
            if (!request.confirmMix()) {
                throw new ApiException("MIXING_CONFIRMATION_REQUIRED", 409, "此次选择会形成双托组混放，请确认后继续");
            }
        }
        pallet.assignLocation(target.getCode());
        palletRepository.save(pallet);
        return getAllocation(planId);
    }

    @Transactional
    public PlanResponse complete(String planId) {
        InboundPlanEntity plan = activePlan(planId);
        List<InboundPalletEntity> pallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        requirePallets(pallets);
        if (pallets.stream().anyMatch(pallet -> pallet.getLocationCode() == null || pallet.getLocationCode().isBlank())) {
            throw new ApiException("PALLET_LOCATION_REQUIRED", 422, "所有托盘都必须先分配具体库位");
        }
        Set<String> codes = pallets.stream().map(InboundPalletEntity::getLocationCode).collect(Collectors.toSet());
        if (codes.size() != pallets.size()) {
            throw new ApiException("DUPLICATE_LOCATION", 422, "当前作业内具体库位不能重复");
        }
        List<WarehouseLocationEntity> locations = locationRepository.findAllByOrderByCodeAsc();
        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        for (InboundPalletEntity pallet : pallets) {
            WarehouseLocationEntity location = byCode.get(pallet.getLocationCode());
            if (location == null || location.getStatus() != LocationStatus.AVAILABLE) {
                throw new ApiException("LOCATION_CHANGED", 409, "目标库位状态已变化，请重新推荐");
            }
            if (!isReachableForCompletion(location, byCode)) {
                throw new ApiException("LOCATION_UNREACHABLE", 422, "存在当前物理不可达的 INNER 库位");
            }
        }
        for (InboundPalletEntity pallet : pallets) {
            WarehouseLocationEntity location = byCode.get(pallet.getLocationCode());
            location.setStatus(LocationStatus.OCCUPIED);
            inventoryRepository.save(new InventoryRecordEntity(
                    "inventory-" + pallet.getId(), location.getCode(), pallet.getPalletNo(), pallet.getProductName()));
        }
        locationRepository.saveAll(locations);
        plan.complete(LocalDateTime.now());
        planRepository.save(plan);
        return toPlanResponse(plan);
    }

    private AllocationResponse applyRecommendation(String planId, List<InboundPalletEntity> targetPallets,
                                                   RecommendationMode mode, Set<String> allowedCodes,
                                                   boolean keepExisting) {
        List<InboundPalletEntity> allPallets = palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId);
        List<WarehouseLocationEntity> locations = locationRepository.findAllByOrderByCodeAsc();
        Set<String> reserved = allPallets.stream()
                .filter(pallet -> !targetPallets.contains(pallet))
                .map(InboundPalletEntity::getLocationCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toSet());
        List<PalletDemand> demands = targetPallets.stream()
                .map(pallet -> new PalletDemand(pallet.getId(), pallet.getCabinetNo(), pallet.getSku(),
                        pallet.getProductName(), pallet.getQuantity()))
                .toList();
        List<LocationSnapshot> snapshots = locations.stream()
                .map(location -> new LocationSnapshot(location.getCode(), location.getXCode(), location.getAisleCode(),
                        location.getSide(), location.getPairedXCode(), location.getYCode(), location.getZCode(),
                        location.getRegion(), location.getStatus(), reserved.contains(location.getCode())))
                .toList();
        RecommendationResult result;
        try {
            result = recommendationEngine.recommend(new RecommendationRequest(
                    demands, snapshots, allowedCodes, mode, false));
        } catch (IllegalArgumentException exception) {
            throw new ApiException("RECOMMENDATION_FAILED", 422, exception.getMessage());
        }
        Map<String, InboundPalletEntity> byId = targetPallets.stream()
                .collect(Collectors.toMap(InboundPalletEntity::getId, value -> value));
        result.assignments().forEach((palletId, locationCode) -> byId.get(palletId).assignLocation(locationCode));
        palletRepository.saveAll(allPallets);
        RecommendationSummaryResponse summary = RecommendationSummaryResponse.from(mode, result.metrics(), Instant.now().toString());
        try {
            snapshotRepository.save(new RecommendationSnapshotEntity(planId, mode,
                    objectMapper.writeValueAsString(summary), LocalDateTime.now()));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法保存推荐说明", exception);
        }
        return getAllocation(planId);
    }

    private RecommendationSummaryResponse readSnapshot(RecommendationSnapshotEntity snapshot) {
        try {
            return objectMapper.readValue(snapshot.getSummaryJson(), RecommendationSummaryResponse.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private List<ItemResponse> itemResponses(String planId) {
        return itemResponses(itemRepository.findAllByPlanIdOrderByIdAsc(planId));
    }

    private List<ItemResponse> itemResponses(List<InboundItemEntity> items) {
        return items.stream().map(item -> new ItemResponse(item.getId(), item.getCabinetNo(), item.getSku(),
                item.getProductName(), item.getQuantity(), item.getMaxPalletCapacity(),
                (item.getQuantity() + item.getMaxPalletCapacity() - 1) / item.getMaxPalletCapacity())).toList();
    }

    private List<PalletResponse> palletResponses(String planId) {
        return palletResponses(palletRepository.findAllByPlanIdOrderByPalletNoAsc(planId));
    }

    private List<PalletResponse> palletResponses(List<InboundPalletEntity> pallets) {
        return pallets.stream().map(pallet -> new PalletResponse(pallet.getId(), pallet.getPalletNo(), pallet.getItemId(),
                pallet.getCabinetNo(), pallet.getSku(), pallet.getProductName(), pallet.getQuantity(), pallet.getLocationCode())).toList();
    }

    private PlanResponse toPlanResponse(InboundPlanEntity plan) {
        List<InboundItemEntity> items = itemRepository.findAllByPlanIdOrderByIdAsc(plan.getId());
        return new PlanResponse(plan.getId(), plan.getPlanNo(), plan.getCargoOwner(), plan.getWarehouseName(),
                items.size() == 1 ? "单品" : "多品", plan.getCabinetCount(), plan.getItemCount(), plan.getReservationTime(),
                plan.getStatus(), plan.getStatus().getLabel(), plan.getStartedAt(), plan.getCompletedAt());
    }

    private InboundPlanEntity plan(String planId) {
        return planRepository.findById(planId)
                .orElseThrow(() -> new ApiException("PLAN_NOT_FOUND", 404, "入库单不存在"));
    }

    private InboundPlanEntity activePlan(String planId) {
        InboundPlanEntity plan = plan(planId);
        if (plan.getStatus() == PlanStatus.RESERVATION_COMPLETED) {
            throw new ApiException("PLAN_NOT_STARTED", 409, "请先开启作业");
        }
        if (plan.getStatus() == PlanStatus.COMPLETED) {
            throw new ApiException("PLAN_COMPLETED", 409, "该入库单已经完成作业");
        }
        return plan;
    }

    private void requirePallets(List<InboundPalletEntity> pallets) {
        if (pallets.isEmpty()) throw new ApiException("PALLET_NOT_GENERATED", 422, "请先批量生成托盘");
    }

    private boolean isReachableForManualSelection(WarehouseLocationEntity location,
                                                  Map<String, WarehouseLocationEntity> byCode,
                                                  Set<String> reserved) {
        WarehouseLocationEntity partner = location.getPairedXCode() == null ? null
                : byCode.get(location.getPairedXCode() + "-" + location.getYCode() + "-" + location.getZCode());
        if (CapacityCalculator.isReachable(location, partner, reserved)) return true;
        // A second pallet in this inbound job may complete a double group whose
        // partner is already a temporary reservation. The final completion
        // check still validates both formal locations and their topology.
        return location.getSide() == LocationSide.INNER
                && partner != null
                && partner.getStatus() == LocationStatus.AVAILABLE
                && reserved.contains(partner.getCode());
    }

    private boolean isReachableForCompletion(WarehouseLocationEntity location,
                                              Map<String, WarehouseLocationEntity> byCode) {
        WarehouseLocationEntity partner = location.getPairedXCode() == null ? null
                : byCode.get(location.getPairedXCode() + "-" + location.getYCode() + "-" + location.getZCode());
        if (location.getStatus() != LocationStatus.AVAILABLE) return false;
        if (location.getSide() != LocationSide.INNER || partner == null) return true;
        return partner.getStatus() == LocationStatus.AVAILABLE;
    }

    private boolean createsMixing(WarehouseLocationEntity target, Map<String, WarehouseLocationEntity> byCode,
                                  List<InboundPalletEntity> pallets, InboundPalletEntity current) {
        if (target.getPairedXCode() == null) return false;
        String partnerCode = target.getPairedXCode() + "-" + target.getYCode() + "-" + target.getZCode();
        return pallets.stream()
                .filter(pallet -> !pallet.getId().equals(current.getId()))
                .filter(pallet -> partnerCode.equals(pallet.getLocationCode()))
                .anyMatch(pallet -> !pallet.getCabinetNo().equals(current.getCabinetNo())
                        || !pallet.getSku().equals(current.getSku()));
    }
}
