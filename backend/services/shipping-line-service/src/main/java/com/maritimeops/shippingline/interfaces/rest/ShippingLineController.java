package com.maritimeops.shippingline.interfaces.rest;

import com.maritimeops.shippingline.application.ShippingLines;
import com.maritimeops.shippingline.domain.ShippingLine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/shipping-lines")
public class ShippingLineController {
    private static final String PATH = "/api/v1/shipping-lines";
    private static final Logger LOG = LoggerFactory.getLogger(ShippingLineController.class);
    private final ShippingLines service;

    public ShippingLineController(ShippingLines service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<View> register(@Valid @RequestBody Registration request) {
        var line = service.register(request.code(), request.profile().toDomain());
        LOG.info("Shipping line registered");
        return ResponseEntity.created(URI.create(PATH + "/" + line.id()))
                .eTag(etag(line)).body(View.from(line));
    }

    @GetMapping("/{id}")
    ResponseEntity<View> get(@PathVariable UUID id) {
        return response(service.get(id));
    }

    @GetMapping
    Listing list(@RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = service.list(page, size);
        return new Listing(result.map(View::from).getContent(), page, size, result.getTotalElements());
    }

    @PutMapping("/{id}")
    ResponseEntity<View> update(@PathVariable UUID id,
                                @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String match,
                                @Valid @RequestBody Profile profile) {
        var line = service.update(id, version(match), profile.toDomain());
        LOG.info("Shipping line profile submitted");
        return response(line);
    }

    @PutMapping("/{id}/status")
    ResponseEntity<View> status(@PathVariable UUID id,
                                @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String match,
                                @Valid @RequestBody StatusUpdate request) {
        var line = service.setStatus(id, version(match), request.status());
        LOG.info("Shipping line status submitted");
        return response(line);
    }

    private static ResponseEntity<View> response(ShippingLine line) {
        return ResponseEntity.ok().eTag(etag(line)).body(View.from(line));
    }

    private static String etag(ShippingLine line) {
        return "\"" + line.version() + "\"";
    }

    private static long version(String match) {
        if (match == null) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Provide the current ETag in If-Match.");
        }
        if (match.matches("\"(0|[1-9][0-9]{0,18})\"")) {
            try {
                return Long.parseLong(match.substring(1, match.length() - 1));
            } catch (NumberFormatException exception) {
                throw invalidEtag();
            }
        }
        throw invalidEtag();
    }

    private static ResponseStatusException invalidEtag() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "If-Match must contain one quoted version.");
    }

    record Registration(@NotBlank @Pattern(regexp = "[A-Za-z0-9]{2,12}") String code,
                        @NotNull @Valid Profile profile) {}

    record Profile(@NotBlank @Size(max = 160) String name,
                   @Email @Size(max = 254) String contactEmail,
                   @Size(max = 32) @Pattern(regexp = "[+0-9(). -]*") String contactPhone) {
        ShippingLine.Profile toDomain() {
            return new ShippingLine.Profile(name, contactEmail, contactPhone);
        }
    }

    record StatusUpdate(@NotNull ShippingLine.Status status) {}

    record View(UUID id, String code, Profile profile, ShippingLine.Status status,
                long version, Instant createdAt, Instant updatedAt) {
        static View from(ShippingLine line) {
            var profile = line.profile();
            return new View(line.id(), line.code(), new Profile(profile.name(), profile.contactEmail(),
                    profile.contactPhone()), line.status(), line.version(), line.createdAt(), line.updatedAt());
        }
    }

    record Listing(List<View> items, int page, int size, long totalElements) {}
}
