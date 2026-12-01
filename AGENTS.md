# MaritimeOps contributor and agent instructions

MaritimeOps is an English-language, Apache-2.0 maritime operations monorepo. The current
scope is Phase 2A, identity and organization authorization. Update ROADMAP.md with verified outcomes
and blockers. Keep docs/development/implementation-status.md synchronized after each verified increment. Obtain direction before advancing phases and propose an ADR for architectural changes.

- Use Java 25, Spring Boot and Maven Wrapper for services, PostgreSQL and Flyway for persistence,
  and Micrometer/OpenTelemetry for instrumentation. Future clients use Angular, JavaFX and
  native Android Kotlin. Keycloak is introduced in Phase 2A, Kafka in Phase 2B and the local Kubernetes/Helm foundation in Phase 2F.
- Keep domain rules independent of frameworks, use records for immutable values, and keep HTTP
  contracts, domain models and persistence separate where responsibilities differ.
- Use pinned stable dependencies and build tools. Keep one database owner per service.
  Use additive versioned Flyway migrations, database constraints, UTC and optimistic locking.
- Validate service-side authorization and tenant scope before enabling public access.
  Never commit secrets, log confidential payloads or trust tenant input without authorization.
- Keep the OpenAPI contract current and render it with Scalar. Evolve REST and event schemas compatibly. When messaging arrives, require
  transactional outbox and idempotent consumers, versioned envelopes and trace propagation.
- Expose service health, bounded metrics, JSON logs and traces from the first service.
- Use `make help`, `make doctor`, `make test-unit` and `make test-integration`.
  Unit tests operate offline after dependency resolution. CI builds and runs unit tests only.
  Integration, environment-dependent contracts, E2E, performance and resilience run locally.
- A feature is done after the build, behavior tests and applicable integration and E2E
  checks pass, migrations and contracts are current, security checks and telemetry are
  verified, and limitations are documented. Report unexecuted checks and their blockers.
- Keep future module directories absent until they have meaningful content. Preserve existing
  work and never publish or modify remote state without explicit authorization.
