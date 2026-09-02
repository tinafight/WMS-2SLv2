package com.wms.demo.domain;

public enum RecommendationMode {
    CONCENTRATION("集中度优先"),
    EFFICIENCY("效率优先");

    private final String label;

    RecommendationMode(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

