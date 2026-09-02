package com.wms.demo.domain;

public enum PlanStatus {
    RESERVATION_COMPLETED("预约完成"),
    IN_PROGRESS("作业中"),
    COMPLETED("完成作业");

    private final String label;

    PlanStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

