package com.wms.demo.web;

import com.wms.demo.service.InboundJobService;
import com.wms.demo.web.dto.AllocationResponse;
import com.wms.demo.web.dto.BulkCapacityRequest;
import com.wms.demo.web.dto.CapacityUpdateRequest;
import com.wms.demo.web.dto.ClearAllocationRequest;
import com.wms.demo.web.dto.JobResponse;
import com.wms.demo.web.dto.LocationOptionResponse;
import com.wms.demo.web.dto.LocationUpdateRequest;
import com.wms.demo.web.dto.RecommendRequest;
import com.wms.demo.web.dto.PlanResponse;
import com.wms.demo.web.dto.ZoneRecommendRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/inbound-jobs/{planId}")
public class InboundJobController {
    private final InboundJobService service;

    public InboundJobController(InboundJobService service) {
        this.service = service;
    }

    @GetMapping
    public JobResponse job(@PathVariable String planId) {
        return service.getJob(planId);
    }

    @PatchMapping("/items/bulk-capacity")
    public JobResponse bulkCapacity(@PathVariable String planId, @Valid @RequestBody BulkCapacityRequest request) {
        return service.bulkUpdateCapacity(planId, request);
    }

    @PatchMapping("/items/{itemId}/capacity")
    public JobResponse updateCapacity(@PathVariable String planId,
                                      @PathVariable String itemId,
                                      @Valid @RequestBody CapacityUpdateRequest request) {
        return service.updateCapacity(planId, itemId, request);
    }

    @PostMapping("/pallets/generate")
    public JobResponse generate(@PathVariable String planId) {
        return service.generatePallets(planId);
    }

    @GetMapping("/allocation")
    public AllocationResponse allocation(@PathVariable String planId) {
        return service.getAllocation(planId);
    }

    @PostMapping("/allocation/recommend")
    public AllocationResponse recommend(@PathVariable String planId, @Valid @RequestBody RecommendRequest request) {
        return service.recommend(planId, request);
    }

    @PostMapping("/allocation/zone-recommend")
    public AllocationResponse zoneRecommend(@PathVariable String planId,
                                            @Valid @RequestBody ZoneRecommendRequest request) {
        return service.zoneRecommend(planId, request);
    }

    @GetMapping("/allocation/location-options")
    public List<LocationOptionResponse> locationOptions(@PathVariable String planId,
                                                        @RequestParam(required = false) String q) {
        return service.locationOptions(planId, q);
    }

    @PostMapping("/allocation/clear")
    public AllocationResponse clear(@PathVariable String planId,
                                    @Valid @RequestBody ClearAllocationRequest request) {
        return service.clearAllocations(planId, request);
    }

    @PutMapping("/pallets/{palletId}/location")
    public AllocationResponse updateLocation(@PathVariable String planId,
                                             @PathVariable String palletId,
                                             @Valid @RequestBody LocationUpdateRequest request) {
        return service.updateLocation(planId, palletId, request);
    }

    @PostMapping("/complete")
    public PlanResponse complete(@PathVariable String planId) {
        return service.complete(planId);
    }
}
