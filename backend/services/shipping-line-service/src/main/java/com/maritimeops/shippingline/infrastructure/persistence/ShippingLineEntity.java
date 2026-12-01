package com.maritimeops.shippingline.infrastructure.persistence;

import com.maritimeops.shippingline.domain.ShippingLine;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shipping_line")
public class ShippingLineEntity {
    @Id
    private UUID id;
    @Column(updatable = false)
    private String code;
    private String name;
    private String contactEmail;
    private String contactPhone;
    @Enumerated(EnumType.STRING)
    private ShippingLine.Status status;
    @Version
    private Long version;
    @Column(updatable = false)
    private Instant createdAt;
    private Instant updatedAt;

    protected ShippingLineEntity() {}

    public ShippingLineEntity(ShippingLine line) {
        id = line.id();
        code = line.code();
        createdAt = line.createdAt();
        apply(line);
    }

    public void apply(ShippingLine line) {
        name = line.profile().name();
        contactEmail = line.profile().contactEmail();
        contactPhone = line.profile().contactPhone();
        status = line.status();
        updatedAt = line.updatedAt();
    }

    public ShippingLine toDomain() {
        return new ShippingLine(id, code, new ShippingLine.Profile(name, contactEmail, contactPhone),
                status, version, createdAt, updatedAt);
    }
}
