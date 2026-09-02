package com.wms.demo.recommendation;

import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.RecommendationMode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pure recommendation engine. It does not know about HTTP or persistence.
 * The search is performed on aisle masks first and on concrete locations second.
 * This keeps the search bounded for the demo's 4-aisle topology while still
 * evaluating every feasible mask combination and every complete candidate.
 */
public final class RecommendationEngine {
    private static final List<String> AISLES = List.of("A01", "A02", "A03", "A04");
    private static final long PRIMARY_WEIGHT = 1_000_000L;
    private static final long SECONDARY_WEIGHT = 1_000L;

    public RecommendationResult recommend(RecommendationRequest request) {
        Objects.requireNonNull(request, "request");
        if (request.pallets().isEmpty()) {
            throw new IllegalArgumentException("没有待分配托盘");
        }

        ResourceIndex resources = ResourceIndex.from(request);
        if (resources.slots().size() < request.pallets().size()) {
            throw new IllegalArgumentException("可用物理库位不足");
        }

        List<Unit> units = groupUnits(request.pallets());
        Candidate best = new Search(resources, units, request.mode(), false).run();
        if (best == null) {
            best = new Search(resources, units, request.mode(), true).run();
        }
        if (best == null) {
            throw new IllegalArgumentException("当前库位资源无法形成完整推荐方案");
        }
        return new RecommendationResult(
                best.assignments().entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().snapshot().code(),
                                (left, right) -> left, LinkedHashMap::new)),
                best.metrics()
        );
    }

    private static List<Unit> groupUnits(List<PalletDemand> pallets) {
        Map<String, List<PalletDemand>> grouped = new LinkedHashMap<>();
        pallets.stream()
                .sorted(Comparator.comparing(PalletDemand::concentrationKey).thenComparing(PalletDemand::palletId))
                .forEach(pallet -> grouped.computeIfAbsent(pallet.concentrationKey(), ignored -> new ArrayList<>())
                        .add(pallet));
        return grouped.entrySet().stream()
                .map(entry -> new Unit(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static long modeSlotCost(Slot slot, RecommendationMode mode) {
        long aisleSeconds = slot.aisleSeconds();
        long ySeconds = slot.ySeconds();
        long primary = mode == RecommendationMode.CONCENTRATION ? aisleSeconds : aisleSeconds + ySeconds;
        long secondary = mode == RecommendationMode.CONCENTRATION ? ySeconds : 0L;
        return primary * PRIMARY_WEIGHT + secondary * SECONDARY_WEIGHT + slot.zPriority();
    }

    private static final class Search {
        private final ResourceIndex resources;
        private final List<Unit> units;
        private final RecommendationMode mode;
        private final boolean allowMixing;
        private final List<List<Integer>> options;
        private final int[] minimumSplit;
        private Candidate best;

        private Search(ResourceIndex resources, List<Unit> units, RecommendationMode mode, boolean allowMixing) {
            this.resources = resources;
            this.units = units;
            this.mode = mode;
            this.allowMixing = allowMixing;
            this.options = new ArrayList<>();
            this.minimumSplit = new int[units.size()];
            buildOptions();
        }

        private void buildOptions() {
            for (Unit unit : units) {
                List<Integer> unitOptions = new ArrayList<>();
                int min = Integer.MAX_VALUE;
                for (int mask = 1; mask < (1 << AISLES.size()); mask++) {
                    if (Integer.bitCount(mask) > unit.pallets().size()) {
                        continue;
                    }
                    int capacity = 0;
                    for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                        if ((mask & (1 << aisle)) != 0) {
                            capacity += resources.slotCountByAisle()[aisle];
                        }
                    }
                    if (capacity >= unit.pallets().size()) {
                        unitOptions.add(mask);
                        min = Math.min(min, Integer.bitCount(mask) - 1);
                    }
                }
                unitOptions.sort(Comparator
                        .comparingInt(Integer::bitCount)
                        .thenComparingLong(mask -> maskSearchCost(mask))
                        .thenComparingInt(Integer::intValue));
                options.add(unitOptions);
                minimumSplit[options.size() - 1] = min == Integer.MAX_VALUE ? Integer.MAX_VALUE : min;
            }
        }

        private long maskSearchCost(int mask) {
            long total = 0;
            for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                if ((mask & (1 << aisle)) != 0) {
                    total += resources.cheapestAisleCost()[aisle];
                }
            }
            return total;
        }

        private Candidate run() {
            if (options.stream().anyMatch(List::isEmpty)) {
                return null;
            }
            int[] masks = new int[units.size()];
            dfs(0, masks, 0, 0, new HashMap<>());
            return best;
        }

        private void dfs(int index, int[] masks, int partialSplit, int partialExtra,
                         Map<String, Integer> cabinetMasks) {
            if (best != null) {
                int lowerSplit = partialSplit;
                int lowerExtra = partialExtra;
                for (int i = index; i < units.size(); i++) {
                    lowerSplit += minimumSplit[i] == Integer.MAX_VALUE ? 999 : (minimumSplit[i] > 0 ? 1 : 0);
                    lowerExtra += minimumSplit[i] == Integer.MAX_VALUE ? 999 : minimumSplit[i];
                }
                if (lowerSplit > best.metrics().splitConcentrationUnitCount()
                        || (lowerSplit == best.metrics().splitConcentrationUnitCount()
                        && lowerExtra > best.metrics().skuExtraAisleCount())) {
                    return;
                }
                int lowerCabinetSplit = cabinetMasks.values().stream().filter(mask -> Integer.bitCount(mask) > 1).count() > Integer.MAX_VALUE
                        ? Integer.MAX_VALUE
                        : (int) cabinetMasks.values().stream().filter(mask -> Integer.bitCount(mask) > 1).count();
                if (lowerCabinetSplit > best.metrics().crossAisleCabinetCount()) {
                    return;
                }
            }

            if (index == units.size()) {
                Candidate candidate = solve(masks);
                if (candidate != null && (best == null || candidate.isBetterThan(best, mode))) {
                    best = candidate;
                }
                return;
            }

            Unit unit = units.get(index);
            for (int mask : options.get(index)) {
                masks[index] = mask;
                Map<String, Integer> nextCabinetMasks = new HashMap<>(cabinetMasks);
                String cabinet = unit.cabinetNo();
                nextCabinetMasks.merge(cabinet, mask, (left, right) -> left | right);
                int split = partialSplit + (Integer.bitCount(mask) > 1 ? 1 : 0);
                int extra = partialExtra + Integer.bitCount(mask) - 1;
                if (best != null && split > best.metrics().splitConcentrationUnitCount()) {
                    continue;
                }
                dfs(index + 1, masks, split, extra, nextCabinetMasks);
            }
        }

        private Candidate solve(int[] masks) {
            CountsSolution counts = allocateCounts(masks);
            if (counts == null) {
                return null;
            }
            Map<String, Slot> assignments = allowMixing
                    ? allocateMixed(counts.counts())
                    : allocateWithoutMixing(counts.counts());
            if (assignments == null) {
                return null;
            }
            return Candidate.from(assignments, units, mode);
        }

        private CountsSolution allocateCounts(int[] masks) {
            int unitCount = units.size();
            int[][] counts = new int[unitCount][AISLES.size()];
            List<Set<String>> mandatoryCodesByAisle = new ArrayList<>();
            for (int i = 0; i < AISLES.size(); i++) {
                mandatoryCodesByAisle.add(new LinkedHashSet<>());
            }

            for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                List<Slot> sorted = resources.slotsByAisle().get(aisle).stream()
                        .sorted(slotComparator(mode))
                        .toList();
                int cursor = 0;
                for (int unit = 0; unit < unitCount; unit++) {
                    if ((masks[unit] & (1 << aisle)) == 0) {
                        continue;
                    }
                    if (cursor >= sorted.size()) {
                        return null;
                    }
                    mandatoryCodesByAisle.get(aisle).add(sorted.get(cursor++).snapshot().code());
                    counts[unit][aisle] = 1;
                }
            }

            int remainingDemand = 0;
            for (int unit = 0; unit < unitCount; unit++) {
                int mandatory = Integer.bitCount(masks[unit]);
                int remaining = units.get(unit).pallets().size() - mandatory;
                if (remaining < 0) {
                    return null;
                }
                remainingDemand += remaining;
            }

            if (remainingDemand > 0) {
                FlowNetwork network = new FlowNetwork(2 + unitCount + AISLES.size()
                        + resources.slots().size());
                int source = 0;
                int unitStart = 1;
                int aisleStart = unitStart + unitCount;
                int slotStart = aisleStart + AISLES.size();
                int sink = slotStart + resources.slots().size();
                @SuppressWarnings("unchecked")
                FlowNetwork.Edge[][] unitAisleEdges = new FlowNetwork.Edge[unitCount][AISLES.size()];

                for (int unit = 0; unit < unitCount; unit++) {
                    int remaining = units.get(unit).pallets().size() - Integer.bitCount(masks[unit]);
                    if (remaining > 0) {
                        network.addEdge(source, unitStart + unit, remaining, 0L);
                    }
                    for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                        if ((masks[unit] & (1 << aisle)) != 0 && remaining > 0) {
                            unitAisleEdges[unit][aisle] = network.addEdge(
                                    unitStart + unit, aisleStart + aisle, remaining, 0L);
                        }
                    }
                }

                int slotIndex = 0;
                for (Slot slot : resources.slots()) {
                    if (mandatoryCodesByAisle.get(slot.aisleIndex()).contains(slot.snapshot().code())) {
                        slotIndex++;
                        continue;
                    }
                    network.addEdge(aisleStart + slot.aisleIndex(), slotStart + slotIndex, 1, 0L);
                    network.addEdge(slotStart + slotIndex, sink, 1, modeSlotCost(slot, mode));
                    slotIndex++;
                }

                int flow = network.minCostMaxFlow(source, sink, remainingDemand);
                if (flow != remainingDemand) {
                    return null;
                }
                for (int unit = 0; unit < unitCount; unit++) {
                    for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                        FlowNetwork.Edge edge = unitAisleEdges[unit][aisle];
                        if (edge != null) {
                            counts[unit][aisle] += edge.originalCapacity() - edge.capacity();
                        }
                    }
                }
            }
            return new CountsSolution(counts);
        }

        private Map<String, Slot> allocateMixed(int[][] counts) {
            Map<String, Slot> assignments = new LinkedHashMap<>();
            Set<String> used = new HashSet<>();
            for (int unitIndex = 0; unitIndex < units.size(); unitIndex++) {
                List<PalletDemand> pallets = units.get(unitIndex).pallets();
                int palletCursor = 0;
                for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                    List<Slot> available = resources.slotsByAisle().get(aisle).stream()
                            .filter(slot -> !used.contains(slot.snapshot().code()))
                            .sorted(slotComparator(mode))
                            .toList();
                    int take = counts[unitIndex][aisle];
                    if (take > available.size()) {
                        return null;
                    }
                    for (int i = 0; i < take; i++) {
                        if (palletCursor >= pallets.size()) {
                            return null;
                        }
                        Slot slot = available.get(i);
                        used.add(slot.snapshot().code());
                        assignments.put(pallets.get(palletCursor++).palletId(), slot);
                    }
                }
                if (palletCursor != pallets.size()) {
                    return null;
                }
            }
            return assignments;
        }

        private Map<String, Slot> allocateWithoutMixing(int[][] counts) {
            Map<String, Slot> assignments = new LinkedHashMap<>();
            Map<String, String> blockOwners = new HashMap<>();
            List<Integer> unitOrder = new ArrayList<>();
            for (int i = 0; i < units.size(); i++) {
                unitOrder.add(i);
            }
            unitOrder.sort(Comparator.comparingInt((Integer i) -> units.get(i).pallets().size()).reversed()
                    .thenComparingInt(Integer::intValue));

            for (int unitIndex : unitOrder) {
                List<PalletDemand> pallets = units.get(unitIndex).pallets();
                int palletCursor = 0;
                for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                    int need = counts[unitIndex][aisle];
                    if (need == 0) {
                        continue;
                    }
                    List<Block> blocks = resources.blocksByAisle().get(aisle).stream()
                            .filter(block -> !blockOwners.containsKey(block.groupKey()))
                            .sorted(blockComparator(mode))
                            .toList();
                    List<Block> full = new ArrayList<>(blocks.stream()
                            .filter(block -> block.availableSlots().size() == 2).toList());
                    List<Block> singles = new ArrayList<>(blocks.stream()
                            .filter(block -> block.availableSlots().size() == 1)
                            .filter(block -> block.groupKey().startsWith("SINGLE|"))
                            .toList());
                    List<Block> half = new ArrayList<>(blocks.stream()
                            .filter(block -> block.availableSlots().size() == 1)
                            .filter(block -> !block.groupKey().startsWith("SINGLE|"))
                            .toList());
                    List<BlockUse> selected = new ArrayList<>();
                    int remaining = need;
                    while (remaining >= 2 && !full.isEmpty()) {
                        Block block = full.remove(0);
                        selected.add(new BlockUse(block, 2));
                        remaining -= 2;
                    }
                    while (remaining > 0 && !singles.isEmpty()) {
                        Block block = singles.remove(0);
                        selected.add(new BlockUse(block, 1));
                        remaining--;
                    }
                    while (remaining > 0 && !half.isEmpty()) {
                        Block block = half.remove(0);
                        selected.add(new BlockUse(block, 1));
                        remaining--;
                    }
                    while (remaining > 0 && !full.isEmpty()) {
                        Block block = full.remove(0);
                        int take = Math.min(remaining, 2);
                        selected.add(new BlockUse(block, take));
                        remaining -= take;
                    }
                    if (remaining > 0) {
                        return null;
                    }
                    for (BlockUse use : selected) {
                        Block block = use.block();
                        blockOwners.put(block.groupKey(), units.get(unitIndex).concentrationKey());
                        List<Slot> slots = block.availableSlots().stream().sorted(slotComparator(mode)).toList();
                        int take = use.take();
                        for (int i = 0; i < take; i++) {
                            assignments.put(pallets.get(palletCursor++).palletId(), slots.get(i));
                        }
                    }
                }
                if (palletCursor != pallets.size()) {
                    return null;
                }
            }
            return assignments;
        }
    }

    private static Comparator<Slot> slotComparator(RecommendationMode mode) {
        return Comparator.comparingLong((Slot slot) -> modeSlotCost(slot, mode))
                .thenComparing(Slot::groupKey)
                .thenComparing(slot -> slot.snapshot().side() == LocationSide.INNER ? 0 : 1)
                .thenComparing(slot -> slot.snapshot().code());
    }

    private static Comparator<Block> blockComparator(RecommendationMode mode) {
        return Comparator.comparingInt((Block block) -> block.availableSlots().size()).reversed()
                .thenComparingLong(block -> block.availableSlots().stream()
                        .mapToLong(slot -> modeSlotCost(slot, mode)).sum())
                .thenComparing(Block::groupKey);
    }

    private record Unit(String concentrationKey, List<PalletDemand> pallets) {
        private Unit {
            pallets = List.copyOf(pallets);
        }

        private String cabinetNo() {
            return pallets.get(0).cabinetNo();
        }
    }

    private record CountsSolution(int[][] counts) {
    }

    private record Slot(LocationSnapshot snapshot, int aisleIndex, String groupKey,
                        int aisleSeconds, int ySeconds, int zPriority) {
    }

    private record Block(String groupKey, List<Slot> availableSlots) {
        private Block {
            availableSlots = List.copyOf(availableSlots);
        }
    }

    private record BlockUse(Block block, int take) {
    }

    private record ResourceIndex(List<Slot> slots, List<List<Slot>> slotsByAisle,
                                 List<List<Block>> blocksByAisle, int[] slotCountByAisle,
                                 long[] cheapestAisleCost) {
        private static ResourceIndex from(RecommendationRequest request) {
            Map<String, LocationSnapshot> byCode = request.locations().stream()
                    .collect(Collectors.toMap(LocationSnapshot::code, location -> location,
                            (left, right) -> left, LinkedHashMap::new));
            Set<String> allowed = request.allowedLocationCodes();
            List<LocationSnapshot> eligibleLocations = request.locations().stream()
                    .filter(location -> location.status() == LocationStatus.AVAILABLE)
                    .filter(location -> !location.reserved())
                    .filter(location -> allowed.isEmpty() || allowed.contains(location.code()))
                    .filter(location -> isReachable(location, byCode))
                    .sorted(Comparator.comparing(LocationSnapshot::code))
                    .toList();

            Map<String, List<Slot>> blockSlots = new LinkedHashMap<>();
            List<List<Slot>> byAisle = new ArrayList<>();
            for (int i = 0; i < AISLES.size(); i++) {
                byAisle.add(new ArrayList<>());
            }
            for (LocationSnapshot location : eligibleLocations) {
                int aisleIndex = AISLES.indexOf(location.aisleCode());
                String groupKey = groupKey(location);
                Slot slot = new Slot(location, aisleIndex, groupKey,
                        aisleSeconds(location.aisleCode()),
                        Integer.parseInt(location.yCode().substring(1)),
                        Integer.parseInt(location.zCode().substring(1)));
                blockSlots.computeIfAbsent(groupKey, ignored -> new ArrayList<>()).add(slot);
                byAisle.get(aisleIndex).add(slot);
            }

            List<List<Block>> blocksByAisle = new ArrayList<>();
            for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                int aisleNumber = aisle;
                Map<String, List<Slot>> groups = blockSlots.values().stream()
                        .filter(slots -> !slots.isEmpty() && slots.get(0).aisleIndex() == aisleNumber)
                        .collect(Collectors.toMap(slots -> slots.get(0).groupKey(), value -> value,
                                (left, right) -> left, LinkedHashMap::new));
                blocksByAisle.add(groups.values().stream()
                        .map(slots -> new Block(slots.get(0).groupKey(), slots))
                        .toList());
            }

            int[] counts = new int[AISLES.size()];
            long[] cheapest = new long[AISLES.size()];
            for (int aisle = 0; aisle < AISLES.size(); aisle++) {
                counts[aisle] = byAisle.get(aisle).size();
                cheapest[aisle] = byAisle.get(aisle).stream()
                        .mapToLong(slot -> modeSlotCost(slot, RecommendationMode.EFFICIENCY)).min().orElse(0L);
            }
            return new ResourceIndex(
                    eligibleLocations.stream().map(location -> {
                        int aisleIndex = AISLES.indexOf(location.aisleCode());
                        return new Slot(location, aisleIndex, groupKey(location),
                                aisleSeconds(location.aisleCode()),
                                Integer.parseInt(location.yCode().substring(1)),
                                Integer.parseInt(location.zCode().substring(1)));
                    }).toList(),
                    byAisle.stream().map(List::copyOf).toList(),
                    blocksByAisle,
                    counts,
                    cheapest
            );
        }

        private static boolean isReachable(LocationSnapshot location, Map<String, LocationSnapshot> byCode) {
            if (location.side() != LocationSide.INNER || location.pairedXCode() == null) {
                return true;
            }
            String pairedCode = location.pairedXCode() + "-" + location.yCode() + "-" + location.zCode();
            LocationSnapshot paired = byCode.get(pairedCode);
            return paired != null && paired.status() == LocationStatus.AVAILABLE && !paired.reserved();
        }

        private static String groupKey(LocationSnapshot location) {
            if (location.pairedXCode() == null) {
                return "SINGLE|" + location.code();
            }
            String pairedCode = location.pairedXCode() + "-" + location.yCode() + "-" + location.zCode();
            return location.code().compareTo(pairedCode) < 0
                    ? location.code() + "|" + pairedCode
                    : pairedCode + "|" + location.code();
        }

        private static int aisleSeconds(String aisle) {
            return switch (aisle) {
                case "A01" -> 1;
                case "A02" -> 2;
                case "A03" -> 3;
                case "A04" -> 4;
                default -> throw new IllegalArgumentException("未知甬道: " + aisle);
            };
        }
    }

    private record Candidate(Map<String, Slot> assignments, RecommendationMetrics metrics) {
        private static Candidate from(Map<String, Slot> assignments, List<Unit> units,
                                      RecommendationMode mode) {
            Map<String, Set<String>> unitAisles = new LinkedHashMap<>();
            Map<String, Set<String>> cabinetAisles = new LinkedHashMap<>();
            Map<String, Integer> groupSlotCounts = new LinkedHashMap<>();
            Map<String, Set<String>> groupUnits = new LinkedHashMap<>();
            long aisleSeconds = 0;
            long ySeconds = 0;
            long zPriority = 0;
            Set<String> allAisles = new java.util.TreeSet<>();

            Map<String, PalletDemand> palletIndex = new HashMap<>();
            for (Unit unit : units) {
                for (PalletDemand pallet : unit.pallets()) {
                    palletIndex.put(pallet.palletId(), pallet);
                }
            }
            for (Map.Entry<String, Slot> entry : assignments.entrySet()) {
                PalletDemand pallet = palletIndex.get(entry.getKey());
                Slot slot = entry.getValue();
                unitAisles.computeIfAbsent(pallet.concentrationKey(), ignored -> new LinkedHashSet<>())
                        .add(slot.snapshot().aisleCode());
                cabinetAisles.computeIfAbsent(pallet.cabinetNo(), ignored -> new LinkedHashSet<>())
                        .add(slot.snapshot().aisleCode());
                groupSlotCounts.merge(slot.groupKey(), 1, Integer::sum);
                groupUnits.computeIfAbsent(slot.groupKey(), ignored -> new LinkedHashSet<>())
                        .add(pallet.concentrationKey());
                aisleSeconds += slot.aisleSeconds();
                ySeconds += slot.ySeconds();
                zPriority += slot.zPriority();
                allAisles.add(slot.snapshot().aisleCode());
            }
            int splitUnits = (int) unitAisles.values().stream().filter(aisles -> aisles.size() > 1).count();
            int unitExtra = unitAisles.values().stream().mapToInt(aisles -> Math.max(0, aisles.size() - 1)).sum();
            int splitCabinets = (int) cabinetAisles.values().stream().filter(aisles -> aisles.size() > 1).count();
            int cabinetExtra = cabinetAisles.values().stream().mapToInt(aisles -> Math.max(0, aisles.size() - 1)).sum();
            int mixedGroups = (int) groupSlotCounts.entrySet().stream()
                    .filter(entry -> !entry.getKey().startsWith("SINGLE|") && entry.getValue() == 2
                            && groupUnits.get(entry.getKey()).size() > 1)
                    .count();
            int halfGroups = (int) groupSlotCounts.entrySet().stream()
                    .filter(entry -> !entry.getKey().startsWith("SINGLE|") && entry.getValue() == 1)
                    .count();
            long total = aisleSeconds + ySeconds;
            String reason = mode == RecommendationMode.CONCENTRATION
                    ? "在满足不混放与集中度指标后，优先选择甬道门距更近的完整方案。"
                    : "在满足不混放与集中度指标后，优先选择甬道与 Y 轴合计作业时间更低的完整方案。";
            RecommendationMetrics metrics = new RecommendationMetrics(
                    assignments.size(),
                    mixedGroups > 0,
                    mixedGroups,
                    splitUnits,
                    unitExtra,
                    splitCabinets,
                    cabinetExtra,
                    new ArrayList<>(allAisles),
                    aisleSeconds,
                    ySeconds,
                    total,
                    zPriority,
                    halfGroups,
                    reason
            );
            return new Candidate(assignments, metrics);
        }

        private boolean isBetterThan(Candidate other, RecommendationMode mode) {
            RecommendationMetrics left = metrics;
            RecommendationMetrics right = other.metrics;
            int compare = Integer.compare(left.splitConcentrationUnitCount(), right.splitConcentrationUnitCount());
            if (compare != 0) return compare < 0;
            compare = Integer.compare(left.skuExtraAisleCount(), right.skuExtraAisleCount());
            if (compare != 0) return compare < 0;
            compare = Integer.compare(left.crossAisleCabinetCount(), right.crossAisleCabinetCount());
            if (compare != 0) return compare < 0;
            compare = Integer.compare(left.cabinetExtraAisleCount(), right.cabinetExtraAisleCount());
            if (compare != 0) return compare < 0;
            if (mode == RecommendationMode.CONCENTRATION) {
                compare = Long.compare(left.aisleSeconds(), right.aisleSeconds());
                if (compare != 0) return compare < 0;
                compare = Long.compare(left.ySeconds(), right.ySeconds());
            } else {
                compare = Long.compare(left.totalOperationSeconds(), right.totalOperationSeconds());
            }
            if (compare != 0) return compare < 0;
            compare = Integer.compare(left.necessaryHalfGroupCount(), right.necessaryHalfGroupCount());
            if (compare != 0) return compare < 0;
            compare = Long.compare(left.zPriority(), right.zPriority());
            if (compare != 0) return compare < 0;
            compare = Integer.compare(left.aisles().size(), right.aisles().size());
            if (compare != 0) return compare < 0;
            return stableKey().compareTo(other.stableKey()) < 0;
        }

        private String stableKey() {
            return assignments.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(entry -> entry.getKey() + "=" + entry.getValue().snapshot().code())
                    .collect(Collectors.joining(";"));
        }
    }

    private static final class FlowNetwork {
        private final List<List<Edge>> graph;

        private FlowNetwork(int nodes) {
            graph = new ArrayList<>(nodes);
            for (int i = 0; i < nodes; i++) {
                graph.add(new ArrayList<>());
            }
        }

        private Edge addEdge(int from, int to, int capacity, long cost) {
            Edge forward = new Edge(to, graph.get(to).size(), capacity, cost, capacity);
            Edge backward = new Edge(from, graph.get(from).size(), 0, -cost, 0);
            graph.get(from).add(forward);
            graph.get(to).add(backward);
            return forward;
        }

        private int minCostMaxFlow(int source, int sink, int requiredFlow) {
            int flow = 0;
            while (flow < requiredFlow) {
                long[] distance = new long[graph.size()];
                java.util.Arrays.fill(distance, Long.MAX_VALUE);
                int[] previousNode = new int[graph.size()];
                int[] previousEdge = new int[graph.size()];
                boolean[] inQueue = new boolean[graph.size()];
                ArrayDeque<Integer> queue = new ArrayDeque<>();
                distance[source] = 0L;
                queue.add(source);
                inQueue[source] = true;
                while (!queue.isEmpty()) {
                    int node = queue.removeFirst();
                    inQueue[node] = false;
                    for (int edgeIndex = 0; edgeIndex < graph.get(node).size(); edgeIndex++) {
                        Edge edge = graph.get(node).get(edgeIndex);
                        if (edge.capacity() <= 0 || distance[node] == Long.MAX_VALUE) {
                            continue;
                        }
                        long next = distance[node] + edge.cost();
                        if (next < distance[edge.to()]) {
                            distance[edge.to()] = next;
                            previousNode[edge.to()] = node;
                            previousEdge[edge.to()] = edgeIndex;
                            if (!inQueue[edge.to()]) {
                                queue.addLast(edge.to());
                                inQueue[edge.to()] = true;
                            }
                        }
                    }
                }
                if (distance[sink] == Long.MAX_VALUE) {
                    break;
                }
                int pushed = requiredFlow - flow;
                for (int node = sink; node != source; node = previousNode[node]) {
                    pushed = Math.min(pushed, graph.get(previousNode[node]).get(previousEdge[node]).capacity());
                }
                for (int node = sink; node != source; node = previousNode[node]) {
                    Edge edge = graph.get(previousNode[node]).get(previousEdge[node]);
                    edge.setCapacity(edge.capacity() - pushed);
                    Edge reverse = graph.get(node).get(edge.reverseIndex());
                    reverse.setCapacity(reverse.capacity() + pushed);
                }
                flow += pushed;
            }
            return flow;
        }

        private static final class Edge {
            private final int to;
            private final int reverseIndex;
            private final long cost;
            private final int originalCapacity;
            private int capacity;

            private Edge(int to, int reverseIndex, int capacity, long cost, int originalCapacity) {
                this.to = to;
                this.reverseIndex = reverseIndex;
                this.capacity = capacity;
                this.cost = cost;
                this.originalCapacity = originalCapacity;
            }

            private int to() { return to; }
            private int reverseIndex() { return reverseIndex; }
            private long cost() { return cost; }
            private int capacity() { return capacity; }
            private int originalCapacity() { return originalCapacity; }
            private void setCapacity(int capacity) { this.capacity = capacity; }
        }
    }
}
