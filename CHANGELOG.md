# Changelog

## Unreleased

- Added user profiles with independent storage, optimistic concurrency and live
  validation of default organization preferences.
- Added organization collaboration grants and an audience-restricted internal
  authorization decision endpoint.

- Added local Keycloak with PKCE clients and an organization service that supports
  subject-bound invitations, role-scoped access, suspension and revocation.
- Added separate local PostgreSQL databases for identity and organization state and a
  local authorization smoke test.

- Added the shipping-line service, PostgreSQL and Flyway, and a versioned REST contract
  rendered with Scalar.
- Added Compose development infrastructure, service telemetry, unit tests and a local
  PostgreSQL integration suite.
- Added backend build and unit test CI and documented future service boundaries.
