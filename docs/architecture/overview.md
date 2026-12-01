# System architecture

```mermaid
flowchart LR
    Operator -->|loopback REST| Shipping[Shipping-line service]
    Shipping -->|JPA and Flyway| DB[(Owned PostgreSQL database)]
    Prometheus -->|scrape| Shipping
    Shipping -->|OTLP spans and JSON logs| Collector
    Collector --> Tempo
    Collector --> Loki
    Grafana --> Prometheus
    Grafana --> Loki
    Grafana --> Tempo
```

The shipping-line context owns registration, profile and operational status.
Port, vessel, voyage, cargo, terminal, gate, booking and notification contexts are planned.
They will own their records and exchange stable references through authenticated APIs and
Kafka contracts. Local Compose publishes selected development ports on loopback.
Kind and cloud-independent Helm deployment enter Phase 8.

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: register
    ACTIVE --> INACTIVE: deactivate
    INACTIVE --> ACTIVE: activate
```

Future authentication uses Authorization Code with PKCE and Keycloak. Each service validates
issuer and audience and resolves organization membership and resource grants. The Phase 1
API exposes a single local registry. Multi-tenant ownership, shipping agent delegation and
cross-organization grants require Phase 2 decisions.

Future Flutter clients will use the same versioned APIs with PKCE, platform-secured token
storage and authorized notification subscriptions for shipment, vessel, booking and
container tracking. Push payloads should carry opaque identifiers and retrieve details after
authentication. Mobile delivery requires separate approval.
