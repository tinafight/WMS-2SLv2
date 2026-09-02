package com.wms.demo.domain;

public enum Region {
    FRONT("前区"),
    MIDDLE("中区"),
    BACK("后区");

    private final String label;

    Region(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

