# MaritimeOps roadmap

## Phase 1 — Shipping-line foundation

1. Establish repository rules, documented scope and version selection.
2. Build the shipping-line lifecycle, PostgreSQL migration, HTTP contract and unit tests.
3. Add local infrastructure, integration tests, CI and telemetry verification.
4. Record executed checks and outstanding acceptance criteria before starting Phase 2.

### Verification

- Built and packaged the shipping-line service on Linux with Java 25.0.5 and Maven 3.9.16.
- Passed four unit tests and three PostgreSQL integration tests via rootless Podman.
  The integration suite checked Flyway, the lifecycle, pagination, concurrent duplicate
  registration, API errors, health, metrics and delivery of Scalar and OpenAPI.
- Verified in a browser that Scalar renders all five API operations and resolves the local server.
- Started the Compose stack and exercised a real registration and retrieval. Prometheus
  scraped the service, Loki and Tempo returned correlated telemetry, Grafana provisioned
  the dashboard and data sources, and Prometheus evaluated the alert rules.
- Configured GitHub Actions for builds and unit tests. Remote workflow execution is pending.
- Linux is the supported Phase 1 host. The container runs as a non-root user.
  Kind and Helm deployment remain Phase 8 work.
- Authentication, tenant isolation, durable audit history, configurable sorting/filtering,
  and idempotency keys are outside the implemented local registry. Resolve tenant ownership
  and external carrier identifiers before moving beyond synthetic data.

## Phase 2 — Core maritime services and security

| Increment | Exit check |
| --- | --- |
| 2A | Verify Phase 1, establish Keycloak and organization membership, then add user profiles, a gateway and tenant-scoped shipping-line commands. |
| 2B | Deliver a transactional outbox with Kafka, replay-safe audit ingestion and failure recovery tests. |
| 2C | Deliver reference data, ports, terminals and berths, including berth compatibility. |
| 2D | Deliver vessel, fleet and versioned route workflows and projections. |
| 2E | Verify local cross-service workflows, synthetic seed data, telemetry and resilience. |
| 2F | Deploy independently packaged services with Helm to Kind and execute smoke tests. |

### Current delivery checkpoint — Phase 2A in progress

- **Implemented and verified:** Keycloak PKCE, organization membership, the independent
  user-profile service, and collaboration grant management. Local integration tests
  verified the internal collaboration decision with signed test tokens. Live Keycloak
  smoke tests verified membership, profile preferences and grant management. Profile
  telemetry was observed in Prometheus, Loki, Tempo and Grafana.
- **Implemented but not verified remotely:** The existing unit-only workflow covers
  all three reactor modules. The equivalent local package command passed.
- **Remaining 2A:** Provision live shipping-line service credentials and verify the
  internal collaboration decision against Keycloak. Add token caching and shared
  security, then the gateway and shipping-line ownership migration and authorization.
- **Not implemented:** Phase 2B through 2F. See the exit checks above and the
  [implementation checkpoint](docs/development/implementation-status.md).

## Later milestones

| Phase | Deliverable |
| --- | --- |
| 3 | Voyages, port calls and berth allocation |
| 4 | Angular operations web application |
| 5 | Cargo, containers, terminal, gate, bookings and notifications |
| 6 | JavaFX operational workstation |
| 7 | Android handheld with offline operation and reconciliation |
| 8 | Production-oriented Kubernetes, CloudNativePG, Strimzi and deployable observability |
| 9 | Simulators, complete workflows, local load and resilience validation |
| 10 | Backup and recovery validation, scaling, security and operations hardening |
| 11 | Flutter customer application, subject to explicit approval |

Billing, customs, maintenance, crewing, incidents, analytics, AIS, partner integrations,
weather, emissions and optimization are future domains.
