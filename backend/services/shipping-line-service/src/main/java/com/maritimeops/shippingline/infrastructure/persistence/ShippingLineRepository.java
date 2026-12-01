package com.maritimeops.shippingline.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ShippingLineRepository extends JpaRepository<ShippingLineEntity, UUID> {}
