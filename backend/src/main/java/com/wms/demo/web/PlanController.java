package com.wms.demo.web;

import com.wms.demo.domain.PlanStatus;
import com.wms.demo.service.InboundJobService;
import com.wms.demo.web.dto.PlanListResponse;
import com.wms.demo.web.dto.PlanResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/plans")
public class PlanController {
    private final InboundJobService service;

    public PlanController(InboundJobService service) {
        this.service = service;
    }

    @GetMapping
    public PlanListResponse list(@RequestParam(required = false) String planNo,
                                 @RequestParam(required = false) PlanStatus status,
                                 @RequestParam(required = false) String owner) {
        return service.listPlans(planNo, status, owner);
    }

    @PostMapping("/{planId}/start")
    public PlanResponse start(@PathVariable String planId) {
        return service.startPlan(planId);
    }
}

