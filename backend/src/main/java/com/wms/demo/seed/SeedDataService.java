package com.wms.demo.seed;

import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.PlanStatus;
import com.wms.demo.domain.Region;
import com.wms.demo.domain.WarehouseTopology;
import com.wms.demo.persistence.entity.InboundItemEntity;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class SeedDataService {
    private final WarehouseLocationRepository locationRepository;
    private final InboundPlanRepository planRepository;
    private final InboundItemRepository itemRepository;
    private final InboundPalletRepository palletRepository;
    private final InventoryRecordRepository inventoryRepository;
    private final RecommendationSnapshotRepository snapshotRepository;
    private final boolean resetOnStart;

    public SeedDataService(WarehouseLocationRepository locationRepository,
                           InboundPlanRepository planRepository,
                           InboundItemRepository itemRepository,
                           InboundPalletRepository palletRepository,
                           InventoryRecordRepository inventoryRepository,
                           RecommendationSnapshotRepository snapshotRepository,
                           @Value("${wms.seed.reset-on-start:true}") boolean resetOnStart) {
        this.locationRepository = locationRepository;
        this.planRepository = planRepository;
        this.itemRepository = itemRepository;
        this.palletRepository = palletRepository;
        this.inventoryRepository = inventoryRepository;
        this.snapshotRepository = snapshotRepository;
        this.resetOnStart = resetOnStart;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void onApplicationReady() {
        if (resetOnStart) {
            resetAndSeed();
        }
    }

    @Transactional
    public void resetAndSeed() {
        snapshotRepository.deleteAllInBatch();
        palletRepository.deleteAllInBatch();
        inventoryRepository.deleteAllInBatch();
        itemRepository.deleteAllInBatch();
        planRepository.deleteAllInBatch();
        locationRepository.deleteAllInBatch();

        List<WarehouseLocationEntity> locations = buildLocations();
        locationRepository.saveAll(locations);
        inventoryRepository.saveAll(locations.stream()
                .filter(location -> location.getStatus() == LocationStatus.OCCUPIED)
                .map(location -> new InventoryRecordEntity(
                        "seed-inventory-" + location.getCode(),
                        location.getCode(),
                        "SEED-" + location.getCode(),
                        "种子库存 / " + location.getCode()))
                .toList());

        List<SeedPlan> plans = seedPlans();
        for (SeedPlan seedPlan : plans) {
            planRepository.save(new InboundPlanEntity(
                    seedPlan.id(), seedPlan.planNo(), "鲜品供应链示范货主", "高架库 A 区",
                    (int) seedPlan.items().stream().map(SeedItem::cabinetNo).distinct().count(),
                    seedPlan.items().size(),
                    LocalDateTime.of(2026, 9, 1, 8, 0).plusDays(seedPlan.index()),
                    PlanStatus.RESERVATION_COMPLETED
            ));
            itemRepository.saveAll(seedPlan.items().stream()
                    .map(item -> new InboundItemEntity(
                            item.id(), seedPlan.id(), item.cabinetNo(), item.sku(), item.productName(),
                            item.quantity(), item.maxPalletCapacity()))
                    .toList());
        }
        assertSeedData(locations);
    }

    public List<WarehouseLocationEntity> buildLocations() {
        Map<String, WarehouseLocationEntity> byCode = new LinkedHashMap<>();
        for (WarehouseTopology.LocationSeed seed : WarehouseTopology.allLocationSeeds()) {
            byCode.put(seed.code(), new WarehouseLocationEntity(
                    seed.code(), seed.code(), seed.xCode(), seed.aisleCode(), seed.side(),
                    seed.pairedXCode(), seed.yCode(), seed.zCode(), seed.region(), LocationStatus.AVAILABLE));
        }

        Map<String, List<DoubleGroup>> groupsByRegion = new HashMap<>();
        for (WarehouseTopology.XDefinition definition : WarehouseTopology.xDefinitions()) {
            if (definition.pairedXCode() == null || definition.code().compareTo(definition.pairedXCode()) > 0) {
                continue;
            }
            for (int y = 1; y <= 20; y++) {
                for (int z = 1; z <= 5; z++) {
                    String yCode = String.format("Y%02d", y);
                    String zCode = String.format("Z%02d", z);
                    WarehouseLocationEntity first = byCode.get(definition.code() + "-" + yCode + "-" + zCode);
                    WarehouseLocationEntity second = byCode.get(definition.pairedXCode() + "-" + yCode + "-" + zCode);
                    WarehouseLocationEntity inner = first.getSide().name().equals("INNER") ? first : second;
                    WarehouseLocationEntity outer = first.getSide().name().equals("OUTER") ? first : second;
                    String key = definition.aisleCode() + "-" + first.getRegion().name();
                    groupsByRegion.computeIfAbsent(key, ignored -> new ArrayList<>())
                            .add(new DoubleGroup(inner, outer));
                }
            }
        }
        groupsByRegion.values().forEach(groups -> groups.sort(Comparator.comparing(group -> group.inner().getCode())));

        Map<String, GroupRule> rules = groupRules();
        for (Map.Entry<String, GroupRule> entry : rules.entrySet()) {
            List<DoubleGroup> groups = groupsByRegion.get(entry.getKey());
            if (groups == null || groups.size() != entry.getValue().groupCount()) {
                throw new IllegalStateException("双托组数量不符合种子规则: " + entry.getKey());
            }
            applyGroupRule(groups, entry.getValue());
        }

        applySingles(byCode, "A01", Map.of(
                Region.FRONT, new SingleRule(2, 13, 15, new int[]{0, 0, 0, 5, 5, 5}),
                Region.MIDDLE, new SingleRule(2, 10, 18, new int[]{0, 1, 4, 5, 5, 3}),
                Region.BACK, new SingleRule(4, 10, 26, new int[]{2, 2, 2, 3, 3, 5, 5, 4})
        ));
        applySingles(byCode, "A04", Map.of(
                Region.FRONT, new SingleRule(2, 1, 27, null),
                Region.MIDDLE, new SingleRule(4, 4, 22, null),
                Region.BACK, new SingleRule(6, 2, 32, null)
        ));

        applyFinalLocationProfile(byCode);

        List<WarehouseLocationEntity> result = new ArrayList<>(byCode.values());
        result.sort(Comparator.comparing(WarehouseLocationEntity::getCode));
        return result;
    }

    private void applyGroupRule(List<DoubleGroup> groups, GroupRule rule) {
        if (rule.emptyByY() != null) {
            Map<Integer, List<DoubleGroup>> byY = new LinkedHashMap<>();
            groups.forEach(group -> byY.computeIfAbsent(Integer.parseInt(group.inner().getYCode().substring(1)), ignored -> new ArrayList<>())
                    .add(group));
            int emptyTotal = 0;
            int halfTotal = 0;
            int occupiedAssigned = 0;
            int disabledAssigned = 0;
            for (int i = 0; i < rule.emptyByY().length; i++) {
                List<DoubleGroup> yGroups = byY.get(i + rule.firstY());
                int empty = rule.emptyByY()[i];
                int half = rule.halfByY()[i];
                emptyTotal += empty;
                halfTotal += half;
                int cursor = 0;
                for (int index = 0; index < empty; index++) {
                    setEmpty(yGroups.get(cursor++));
                }
                for (int index = 0; index < half; index++) {
                    setInnerOccupied(yGroups.get(cursor++));
                }
                while (cursor < yGroups.size()) {
                    if (occupiedAssigned < rule.occupiedBothCount()) {
                        setOccupied(yGroups.get(cursor++));
                        occupiedAssigned++;
                    } else {
                        setDisabled(yGroups.get(cursor++));
                        disabledAssigned++;
                    }
                }
            }
            if (emptyTotal != rule.emptyCount() || halfTotal != rule.halfCount()
                    || occupiedAssigned != rule.occupiedBothCount()
                    || disabledAssigned != rule.disabledBothCount()) {
                throw new IllegalStateException("Y 轴双托规则不一致");
            }
            return;
        }

        int cursor = 0;
        for (int i = 0; i < rule.emptyCount(); i++) setEmpty(groups.get(cursor++));
        for (int i = 0; i < rule.halfCount(); i++) setInnerOccupied(groups.get(cursor++));
        for (int i = 0; i < rule.occupiedBothCount(); i++) setOccupied(groups.get(cursor++));
        for (int i = 0; i < rule.disabledBothCount(); i++) setDisabled(groups.get(cursor++));
        if (cursor != groups.size()) {
            throw new IllegalStateException("双托组规则未覆盖全部组");
        }
    }

    /**
     * Keep the formal area totals and the documented A01/A02 availability profile
     * while distributing half-filled double groups in the physically reachable
     * direction: INNER occupied, OUTER available.
     */
    private void applyFinalLocationProfile(Map<String, WarehouseLocationEntity> byCode) {
        configureRegion(byCode, "A01", Region.FRONT,
                new int[]{0, 0, 0, 2, 3, 5}, new int[]{0, 0, 0, 0, 0, 0}, 15, 5);
        configureRegion(byCode, "A01", Region.MIDDLE,
                new int[]{2, 2, 2, 5, 5, 5}, new int[]{1, 1, 1, 0, 0, 0}, 3, 3);
        configureRegion(byCode, "A01", Region.BACK,
                new int[]{5, 5, 5, 5, 5, 5, 5, 5}, new int[]{0, 0, 0, 0, 0, 0, 0, 0}, 0, 0);
        configureSingles(byCode, "A01", Region.FRONT, 28, 2);
        configureSingles(byCode, "A01", Region.MIDDLE, 28, 2);
        configureSingles(byCode, "A01", Region.BACK, 30, 10);

        configureRegion(byCode, "A02", Region.FRONT,
                new int[]{10, 10, 7, 7, 5, 5}, new int[]{0, 0, 1, 1, 0, 0}, 9, 5);
        configureRegion(byCode, "A02", Region.MIDDLE,
                new int[]{7, 7, 5, 5, 5, 5}, new int[]{1, 1, 0, 0, 0, 0}, 18, 6);
        configureRegion(byCode, "A02", Region.BACK,
                new int[]{5, 5, 5, 5, 2, 2, 0, 0}, new int[]{0, 0, 0, 0, 1, 1, 0, 0}, 45, 9);

        configureRegionWithoutY(byCode, "A04", Region.FRONT, 24, 0, 5, 1);
        configureRegionWithoutY(byCode, "A04", Region.MIDDLE, 24, 0, 6, 0);
        configureRegionWithoutY(byCode, "A04", Region.BACK, 29, 1, 5, 5);
        configureSingles(byCode, "A04", Region.FRONT, 24, 6);
        configureSingles(byCode, "A04", Region.MIDDLE, 20, 10);
        configureSingles(byCode, "A04", Region.BACK, 38, 2);
    }

    private void configureRegion(Map<String, WarehouseLocationEntity> byCode, String aisle, Region region,
                                 int[] emptyByY, int[] innerOccupiedByY,
                                 int occupiedBothCount, int disabledBothCount) {
        List<DoubleGroup> groups = groups(byCode, aisle, region);
        int firstY = regionStartY(region);
        int occupiedAssigned = 0;
        int disabledAssigned = 0;
        for (int index = 0; index < emptyByY.length; index++) {
            int y = firstY + index;
            List<DoubleGroup> yGroups = groups.stream()
                    .filter(group -> Integer.parseInt(group.inner().getYCode().substring(1)) == y)
                    .toList();
            int cursor = 0;
            for (int count = 0; count < emptyByY[index]; count++) setEmpty(yGroups.get(cursor++));
            for (int count = 0; count < innerOccupiedByY[index]; count++) {
                setInnerOccupied(yGroups.get(cursor++));
            }
            while (cursor < yGroups.size()) {
                if (occupiedAssigned < occupiedBothCount) {
                    setOccupied(yGroups.get(cursor++));
                    occupiedAssigned++;
                } else {
                    setDisabled(yGroups.get(cursor++));
                    disabledAssigned++;
                }
            }
        }
        require(occupiedAssigned == occupiedBothCount && disabledAssigned == disabledBothCount,
                "重排后的双托组规则不一致: " + aisle + "-" + region);
    }

    private void configureRegionWithoutY(Map<String, WarehouseLocationEntity> byCode, String aisle, Region region,
                                         int emptyCount, int innerOccupiedCount,
                                         int occupiedBothCount, int disabledBothCount) {
        List<DoubleGroup> groups = groups(byCode, aisle, region);
        int cursor = 0;
        for (int count = 0; count < emptyCount; count++) setEmpty(groups.get(cursor++));
        for (int count = 0; count < innerOccupiedCount; count++) setInnerOccupied(groups.get(cursor++));
        for (int count = 0; count < occupiedBothCount; count++) setOccupied(groups.get(cursor++));
        for (int count = 0; count < disabledBothCount; count++) setDisabled(groups.get(cursor++));
        require(cursor == groups.size(), "重排后的双托组未覆盖全部组: " + aisle + "-" + region);
    }

    private void configureSingles(Map<String, WarehouseLocationEntity> byCode, String aisle, Region region,
                                  int occupiedCount, int disabledCount) {
        List<WarehouseLocationEntity> singles = byCode.values().stream()
                .filter(location -> location.getAisleCode().equals(aisle))
                .filter(location -> location.getPairedXCode() == null)
                .filter(location -> location.getRegion() == region)
                .sorted(Comparator.comparing(WarehouseLocationEntity::getCode))
                .toList();
        require(singles.size() == occupiedCount + disabledCount,
                "重排后的单深位数量不一致: " + aisle + "-" + region);
        for (int index = 0; index < occupiedCount; index++) setOccupied(singles.get(index));
        for (int index = occupiedCount; index < singles.size(); index++) setDisabled(singles.get(index));
    }

    private List<DoubleGroup> groups(Map<String, WarehouseLocationEntity> byCode, String aisle, Region region) {
        return byCode.values().stream()
                .filter(location -> location.getAisleCode().equals(aisle))
                .filter(location -> location.getSide().name().equals("INNER"))
                .filter(location -> location.getRegion() == region)
                .map(inner -> new DoubleGroup(inner,
                        byCode.get(inner.getPairedXCode() + "-" + inner.getYCode() + "-" + inner.getZCode())))
                .sorted(Comparator.comparing((DoubleGroup group) -> group.inner().getYCode())
                        .thenComparing(group -> group.inner().getCode()))
                .toList();
    }

    private void applySingles(Map<String, WarehouseLocationEntity> byCode, String aisle,
                              Map<Region, SingleRule> rules) {
        for (Map.Entry<Region, SingleRule> entry : rules.entrySet()) {
            Region region = entry.getKey();
            SingleRule rule = entry.getValue();
            List<WarehouseLocationEntity> singles = byCode.values().stream()
                    .filter(location -> location.getAisleCode().equals(aisle) && location.getPairedXCode() == null)
                    .filter(location -> location.getRegion() == region)
                    .sorted(Comparator.comparing(WarehouseLocationEntity::getCode))
                    .toList();
            if (singles.size() != rule.totalCount()) {
                throw new IllegalStateException("单深位数量不符合种子规则: " + aisle + "-" + region);
            }
            if (rule.availableByY() == null) {
                int cursor = 0;
                for (int i = 0; i < rule.availableCount(); i++) setAvailable(singles.get(cursor++));
                for (int i = 0; i < rule.occupiedCount(); i++) setOccupied(singles.get(cursor++));
                for (int i = 0; i < rule.disabledCount(); i++) setDisabled(singles.get(cursor++));
            } else {
                Map<Integer, List<WarehouseLocationEntity>> byY = new LinkedHashMap<>();
                singles.forEach(single -> byY.computeIfAbsent(Integer.parseInt(single.getYCode().substring(1)), ignored -> new ArrayList<>())
                        .add(single));
                List<WarehouseLocationEntity> remaining = new ArrayList<>();
                int[] availableByY = rule.availableByY();
                for (int index = 0; index < availableByY.length; index++) {
                    List<WarehouseLocationEntity> yLocations = byY.get(index + regionStartY(region));
                    for (int z = 0; z < availableByY[index]; z++) setAvailable(yLocations.get(z));
                    remaining.addAll(yLocations.subList(availableByY[index], yLocations.size()));
                }
                int cursor = 0;
                for (int i = 0; i < rule.disabledCount(); i++) setDisabled(remaining.get(cursor++));
                for (int i = 0; i < rule.occupiedCount(); i++) setOccupied(remaining.get(cursor++));
            }
        }
    }

    private int regionStartY(Region region) {
        return switch (region) {
            case FRONT -> 1;
            case MIDDLE -> 7;
            case BACK -> 13;
        };
    }

    private Map<String, GroupRule> groupRules() {
        Map<String, GroupRule> rules = new LinkedHashMap<>();
        rules.put("A01-FRONT", GroupRule.byY(30, 1, new int[]{0, 0, 0, 0, 0, 1},
                new int[]{0, 0, 0, 0, 0, 3}, 1, 3, 21, 5));
        rules.put("A01-MIDDLE", GroupRule.byY(30, 7, new int[]{2, 1, 0, 1, 2, 2},
                new int[]{1, 2, 1, 3, 1, 3}, 8, 11, 8, 3));
        rules.put("A01-BACK", GroupRule.byY(40, 13, new int[]{4, 4, 4, 3, 3, 2, 1, 1},
                new int[]{0, 0, 0, 1, 1, 1, 3, 4}, 22, 10, 5, 3));
        rules.put("A02-FRONT", GroupRule.byY(60, 1, new int[]{10, 10, 5, 5, 5, 5},
                new int[]{0, 0, 5, 5, 0, 0}, 40, 10, 5, 5));
        rules.put("A02-MIDDLE", GroupRule.byY(60, 7, new int[]{5, 5, 5, 5, 5, 5},
                new int[]{5, 5, 0, 0, 0, 0}, 30, 10, 14, 6));
        rules.put("A02-BACK", GroupRule.byY(80, 13, new int[]{5, 5, 5, 5, 0, 0, 0, 0},
                new int[]{0, 0, 0, 0, 5, 5, 0, 0}, 20, 10, 41, 9));
        rules.put("A03-FRONT", GroupRule.generic(60, 25, 10, 19, 6));
        rules.put("A03-MIDDLE", GroupRule.generic(60, 25, 10, 19, 6));
        rules.put("A03-BACK", GroupRule.generic(80, 27, 16, 29, 8));
        rules.put("A04-FRONT", GroupRule.generic(30, 6, 9, 12, 3));
        rules.put("A04-MIDDLE", GroupRule.generic(30, 8, 10, 9, 3));
        rules.put("A04-BACK", GroupRule.generic(40, 8, 11, 18, 3));
        return rules;
    }

    private void assertSeedData(List<WarehouseLocationEntity> locations) {
        require(locations.size() == 1400, "库位总数必须为 1400");
        require(locations.stream().filter(location -> location.getStatus() == LocationStatus.OCCUPIED).count() == 560,
                "已使用库位必须为 560");
        require(locations.stream().filter(location -> location.getStatus() == LocationStatus.DISABLED).count() == 140,
                "停用库位必须为 140");
        require(locations.stream().filter(location -> location.getStatus() == LocationStatus.AVAILABLE).count() == 700,
                "空库位必须为 700");

        Map<String, long[]> expected = Map.ofEntries(
                Map.entry("A01-FRONT", new long[]{90, 58, 12, 20}),
                Map.entry("A01-MIDDLE", new long[]{90, 37, 8, 45}),
                Map.entry("A01-BACK", new long[]{120, 30, 10, 80}),
                Map.entry("A02-FRONT", new long[]{120, 20, 10, 90}),
                Map.entry("A02-MIDDLE", new long[]{120, 38, 12, 70}),
                Map.entry("A02-BACK", new long[]{160, 92, 18, 50}),
                Map.entry("A03-FRONT", new long[]{120, 48, 12, 60}),
                Map.entry("A03-MIDDLE", new long[]{120, 48, 12, 60}),
                Map.entry("A03-BACK", new long[]{160, 74, 16, 70}),
                Map.entry("A04-FRONT", new long[]{90, 34, 8, 48}),
                Map.entry("A04-MIDDLE", new long[]{90, 32, 10, 48}),
                Map.entry("A04-BACK", new long[]{120, 49, 12, 59})
        );
        for (Map.Entry<String, long[]> entry : expected.entrySet()) {
            String[] parts = entry.getKey().split("-");
            List<WarehouseLocationEntity> area = locations.stream()
                    .filter(location -> location.getAisleCode().equals(parts[0]) && location.getRegion().name().equals(parts[1]))
                    .toList();
            long occupied = area.stream().filter(location -> location.getStatus() == LocationStatus.OCCUPIED).count();
            long disabled = area.stream().filter(location -> location.getStatus() == LocationStatus.DISABLED).count();
            long available = area.stream().filter(location -> location.getStatus() == LocationStatus.AVAILABLE).count();
            require(area.size() == entry.getValue()[0] && occupied == entry.getValue()[1]
                            && disabled == entry.getValue()[2] && available == entry.getValue()[3],
                    "区域种子统计不一致: " + entry.getKey());
        }

        List<String> a01Expected = List.of("0,0,0,4,6,10,5,5,5,10,10,10,10,10,10,10,10,10,10,10");
        List<String> a02Expected = List.of("20,20,15,15,10,10,15,15,10,10,10,10,10,10,10,10,5,5,0,0");
        require(availableByY(locations, "A01").equals(a01Expected.get(0)), "A01 Y 空位分布不一致");
        require(availableByY(locations, "A02").equals(a02Expected.get(0)), "A02 Y 空位分布不一致");

        Map<String, Long> singleEmptyByAisle = singleEmptyByAisle(locations);
        require(singleEmptyByAisle.getOrDefault("A01", 0L) == 3
                        && singleEmptyByAisle.getOrDefault("A02", 0L) == 6
                        && singleEmptyByAisle.getOrDefault("A03", 0L) == 36
                        && singleEmptyByAisle.getOrDefault("A04", 0L) == 1,
                "单空库位分布不符合种子规则");
        require(innerEmptyWithOccupiedOuter(locations) == 0,
                "测试库位不得出现内空外有");
    }

    private String availableByY(List<WarehouseLocationEntity> locations, String aisle) {
        return java.util.stream.IntStream.rangeClosed(1, 20)
                .mapToObj(y -> String.valueOf(locations.stream()
                        .filter(location -> location.getAisleCode().equals(aisle))
                        .filter(location -> Integer.parseInt(location.getYCode().substring(1)) == y)
                        .filter(location -> location.getStatus() == LocationStatus.AVAILABLE)
                        .count()))
                .collect(java.util.stream.Collectors.joining(","));
    }

    private Map<String, Long> singleEmptyByAisle(List<WarehouseLocationEntity> locations) {
        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(java.util.stream.Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        Map<String, Long> result = new HashMap<>();
        locations.stream()
                .filter(location -> location.getPairedXCode() == null
                        && location.getStatus() == LocationStatus.AVAILABLE)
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

    private long innerEmptyWithOccupiedOuter(List<WarehouseLocationEntity> locations) {
        Map<String, WarehouseLocationEntity> byCode = locations.stream()
                .collect(java.util.stream.Collectors.toMap(WarehouseLocationEntity::getCode, value -> value));
        return locations.stream()
                .filter(location -> location.getSide().name().equals("INNER")
                        && location.getStatus() == LocationStatus.AVAILABLE)
                .map(location -> byCode.get(location.getPairedXCode() + "-"
                        + location.getYCode() + "-" + location.getZCode()))
                .filter(outer -> outer != null && outer.getStatus() == LocationStatus.OCCUPIED)
                .count();
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private void setEmpty(DoubleGroup group) { setAvailable(group.inner()); setAvailable(group.outer()); }
    private void setOccupied(DoubleGroup group) { setOccupied(group.inner()); setOccupied(group.outer()); }
    private void setDisabled(DoubleGroup group) { setDisabled(group.inner()); setDisabled(group.outer()); }
    private void setInnerOccupied(DoubleGroup group) { setOccupied(group.inner()); setAvailable(group.outer()); }
    private void setAvailable(WarehouseLocationEntity location) { location.setStatus(LocationStatus.AVAILABLE); }
    private void setOccupied(WarehouseLocationEntity location) { location.setStatus(LocationStatus.OCCUPIED); }
    private void setDisabled(WarehouseLocationEntity location) { location.setStatus(LocationStatus.DISABLED); }

    private List<SeedPlan> seedPlans() {
        List<SeedPlan> result = new ArrayList<>();
        result.add(plan(1, "PLN-001", item("001-01", "CAB-A01", "SKU-A01", "冻牛前", 10100, 100)));
        result.add(plan(2, "PLN-002", item("002-01", "CAB-A02", "SKU-A02", "牛腱", 6700, 100), item("002-02", "CAB-A02", "SKU-A03", "牛肋", 1500, 100)));
        result.add(plan(3, "PLN-003", item("003-01", "CAB-A03", "SKU-A04", "鸡翅", 8000, 100), item("003-02", "CAB-A03", "SKU-A05", "鸡腿", 8000, 100)));
        result.add(plan(4, "PLN-004", item("004-01", "CAB-B01", "SKU-B01", "羊排", 10100, 100), item("004-02", "CAB-B02", "SKU-B02", "羊腿", 8000, 100)));
        result.add(plan(5, "PLN-005", item("005-01", "CAB-C01", "SKU-C01", "牛肉卷", 2900, 100), item("005-02", "CAB-C01", "SKU-C02", "牛肉片", 1300, 100), item("005-03", "CAB-C01", "SKU-C03", "牛肉粒", 2000, 100)));
        result.add(plan(6, "PLN-006", item("006-01", "CAB-C02", "SKU-C04", "猪五花", 10100, 100)));
        result.add(plan(7, "PLN-007", item("007-01", "CAB-C03", "SKU-C05", "猪肋排", 10000, 100)));
        result.add(plan(8, "PLN-008", item("008-01", "CAB-D01", "SKU-D01", "三文鱼", 14500, 100)));
        result.add(plan(9, "PLN-009", item("009-01", "CAB-D02", "SKU-D02", "鳕鱼", 14600, 100)));
        result.add(plan(10, "PLN-010", item("010-01", "CAB-D03", "SKU-D03", "巴沙鱼", 22000, 100)));
        result.add(plan(11, "PLN-011", item("011-01", "CAB-E01", "SKU-E01", "牛板腱", 3000, 100)));
        result.add(plan(12, "PLN-012", item("012-01", "CAB-E02", "SKU-E02", "牛霖", 4000, 100), item("012-02", "CAB-E02", "SKU-E03", "牛腩", 3500, 100)));
        result.add(plan(13, "PLN-013", item("013-01", "CAB-F01", "SKU-F01", "冻鸡", 60000, 100)));
        result.add(plan(14, "PLN-014", item("014-01", "CAB-F02", "SKU-F02", "鸭腿", 12000, 100)));
        result.add(plan(15, "PLN-015", item("015-01", "CAB-G01", "SKU-G01", "海鲜组合一", 6000, 100), item("015-02", "CAB-G02", "SKU-G02", "海鲜组合二", 6000, 100)));
        result.add(plan(16, "PLN-016", item("016-01", "CAB-H01", "SKU-H01", "示范品 H01", 1000, 50), item("016-02", "CAB-H01", "SKU-H02", "示范品 H02", 1250, 75), item("016-03", "CAB-H01", "SKU-H03", "示范品 H03", 1875, 125), item("016-04", "CAB-H01", "SKU-H04", "示范品 H04", 2300, 100)));
        result.add(plan(17, "PLN-017", item("017-01", "CAB-H02", "SKU-I01", "搜索样品一", 1200, 100), item("017-02", "CAB-H02", "SKU-I02", "搜索样品二", 1200, 100), item("017-03", "CAB-H02", "SKU-I03", "搜索样品三", 1200, 100), item("017-04", "CAB-H02", "SKU-I04", "搜索样品四", 1200, 100)));
        result.add(plan(18, "PLN-018", item("018-01", "CAB-I01", "SKU-J01", "海鲜拼盘", 9000, 100)));
        result.add(plan(19, "PLN-019", item("019-01", "CAB-I02", "SKU-J02", "牛排", 8000, 100)));
        result.add(plan(20, "PLN-020", item("020-01", "CAB-J01", "SKU-K01", "联合品项一", 10000, 100), item("020-02", "CAB-J01", "SKU-K02", "联合品项二", 10000, 100), item("020-03", "CAB-J02", "SKU-K03", "联合品项三", 10000, 100)));
        return result;
    }

    private SeedPlan plan(int index, String planNo, SeedItem... items) {
        return new SeedPlan("plan-" + String.format("%03d", index), planNo, index - 1, List.of(items));
    }

    private SeedItem item(String suffix, String cabinet, String sku, String name, int quantity, int capacity) {
        return new SeedItem("item-" + suffix, cabinet, sku, name, quantity, capacity);
    }

    private record DoubleGroup(WarehouseLocationEntity inner, WarehouseLocationEntity outer) {
    }

    private record SingleRule(int disabledCount, int occupiedCount, int availableCount, int[] availableByY) {
        private int totalCount() { return disabledCount + occupiedCount + availableCount; }
    }

    private record GroupRule(int groupCount, int firstY, int[] emptyByY, int[] halfByY,
                             int emptyCount, int halfCount,
                             int occupiedBothCount, int disabledBothCount) {
        private static GroupRule byY(int groups, int firstY, int[] emptyByY, int[] halfByY,
                                     int empty, int half, int occupied, int disabled) {
            return new GroupRule(groups, firstY, emptyByY, halfByY,
                    empty, half, occupied, disabled);
        }

        private static GroupRule generic(int groups, int empty, int half,
                                         int occupied, int disabled) {
            return new GroupRule(groups, 0, null, null, empty, half,
                    occupied, disabled);
        }

    }

    private record SeedPlan(String id, String planNo, int index, List<SeedItem> items) {
    }

    private record SeedItem(String id, String cabinetNo, String sku, String productName,
                            int quantity, int maxPalletCapacity) {
    }
}
