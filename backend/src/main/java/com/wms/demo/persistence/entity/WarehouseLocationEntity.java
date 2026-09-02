package com.wms.demo.persistence.entity;

import com.wms.demo.domain.LocationSide;
import com.wms.demo.domain.LocationStatus;
import com.wms.demo.domain.Region;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "warehouse_location")
public class WarehouseLocationEntity {
    @Id
    @Column(length = 32)
    private String id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 8)
    private String xCode;

    @Column(nullable = false, length = 8)
    private String aisleCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private LocationSide side;

    @Column(length = 8)
    private String pairedXCode;

    @Column(nullable = false, length = 8)
    private String yCode;

    @Column(nullable = false, length = 8)
    private String zCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Region region;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private LocationStatus status;

    protected WarehouseLocationEntity() {
    }

    public WarehouseLocationEntity(String id, String code, String xCode, String aisleCode,
                                   LocationSide side, String pairedXCode, String yCode,
                                   String zCode, Region region, LocationStatus status) {
        this.id = id;
        this.code = code;
        this.xCode = xCode;
        this.aisleCode = aisleCode;
        this.side = side;
        this.pairedXCode = pairedXCode;
        this.yCode = yCode;
        this.zCode = zCode;
        this.region = region;
        this.status = status;
    }

    public String getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getXCode() {
        return xCode;
    }

    public String getAisleCode() {
        return aisleCode;
    }

    public LocationSide getSide() {
        return side;
    }

    public String getPairedXCode() {
        return pairedXCode;
    }

    public String getYCode() {
        return yCode;
    }

    public String getZCode() {
        return zCode;
    }

    public Region getRegion() {
        return region;
    }

    public LocationStatus getStatus() {
        return status;
    }

    public void setStatus(LocationStatus status) {
        this.status = status;
    }
}

