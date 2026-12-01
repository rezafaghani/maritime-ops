package com.maritimeops.shippingline.application;

import com.maritimeops.shippingline.domain.ShippingLine;
import com.maritimeops.shippingline.infrastructure.persistence.ShippingLineEntity;
import com.maritimeops.shippingline.infrastructure.persistence.ShippingLineRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.UnaryOperator;

@Service
@Transactional(readOnly = true)
public class ShippingLines {
    private final ShippingLineRepository repository;

    public ShippingLines(ShippingLineRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ShippingLine register(String code, ShippingLine.Profile profile) {
        var line = ShippingLine.register(code, profile, now());
        return repository.saveAndFlush(new ShippingLineEntity(line)).toDomain();
    }

    public ShippingLine get(UUID id) {
        return find(id).toDomain();
    }

    public Page<ShippingLine> list(int page, int size) {
        return repository.findAll(PageRequest.of(page, size, Sort.by("code"))).map(ShippingLineEntity::toDomain);
    }

    @Transactional
    public ShippingLine update(UUID id, long version, ShippingLine.Profile profile) {
        return change(id, version, line -> line.updateProfile(profile, now()));
    }

    @Transactional
    public ShippingLine setStatus(UUID id, long version, ShippingLine.Status status) {
        return change(id, version, line -> line.changeStatus(status, now()));
    }

    private ShippingLine change(UUID id, long version, UnaryOperator<ShippingLine> transition) {
        var entity = find(id);
        var current = entity.toDomain();
        if (current.version() != version) {
            throw new StaleVersion();
        }
        entity.apply(transition.apply(current));
        repository.flush();
        return entity.toDomain();
    }

    private ShippingLineEntity find(UUID id) {
        return repository.findById(id).orElseThrow(NotFound::new);
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public static final class NotFound extends RuntimeException {}
    public static final class StaleVersion extends RuntimeException {}
}
