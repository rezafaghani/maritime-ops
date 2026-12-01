# Implementation status

## Checkpoint

Phase 2A is in progress. This checkpoint includes user profiles and organization
collaboration grants. Phase 2B is gated on completion of Phase 2A security.

| Service | Database | Public business routes | Reactor package | Unit tests | Local integration tests |
| --- | --- | --- | --- | ---: | ---: |
| shipping-line-service | shipping_line | /api/v1/shipping-lines | Passed | 4 passed | 3 passed |
| organization-service | maritime_organization | /api/v1/organizations and collaboration grants | Passed | 2 passed | 3 passed |
| user-profile-service | maritime_user_profile | /api/v1/users/me and /api/v1/users/me/preferences | Passed | 2 passed | 2 passed |

Keycloak 26.8.2 owns `maritime_keycloak`. Profiles and organizations use independent
PostgreSQL login roles and Flyway migrations. The shipping-line service still uses
the Phase 1 local database bootstrap login and unauthenticated loopback registry.
Profile and organization images were built and tested locally under Podman.

## Verified behavior

- Profile provisioning uses an atomic insert with issuer and subject as its primary
  key. PostgreSQL integration tests verify competing requests, private access,
  lifecycle, stale writes and fail-closed behavior when organization lookups fail.
- Launching the organization and profile services preserved existing database data
  while applying the additive collaboration grant migration. Live Keycloak PKCE
  credentials reached both APIs. The smoke check verified profile preferences and
  grant creation and revocation. Test-issued tokens verified the internal decision
  endpoint, audience and role requirements, expiry, suspension and concurrent revoke.
- Prometheus scraped profile business metrics, Loki returned a correlated JSON log,
  Tempo received one trace spanning the profile service and organization service,
  and Grafana showed the new dashboard with real Prometheus data. The profile alert
  rule evaluated successfully. This was an evaluation check, with alert firing left
  for a targeted resilience test.
- The exact unit-only Maven package lifecycle passed locally for all three modules.
  No remote workflow was started. No isolated OpenAPI contract or resilience suite
  was executed this checkpoint.

JaCoCo unit-only coverage was measured independently of Failsafe. Whole-module
line and branch coverage was 19/106 and 12/24 for shipping lines, 2/184 and 12/96 for
organizations, and 9/103 and 4/40 for profiles. The ShippingLine, MembershipPolicy
and PreferenceRules classes achieved full line and branch coverage in that measurement.
Broader application logic is exercised by integration tests and needs more unit coverage.

## Decisions and outstanding verification

Issuer and subject define profile ownership. Profile membership checks forward the
end-user token to the organization service because both explicitly accept the same
audience. The profile lands on the user's own live membership endpoint. A profile
preference never grants authority. A dedicated internal collaboration decision
requires a trusted service token and separately validated end-user token. Collaboration
uses one PostgreSQL statement for the grant, organization and membership snapshot.
See [profile ownership](../security/user-profiles.md) and
[collaboration authorization](../security/organizations.md).

The internal decision tests use signed test JWTs. Live Keycloak client credentials
for `maritime-shipping-line` and actual downstream enforcement remain pending. No
environmental blocker prevented the verified checkpoint. Kafka topics, event
producers and consumers, outbox, audit, maritime infrastructure and fleet services,
full-platform E2E and resilience suites, and Kubernetes remain unimplemented.

## Reproduce and resume

```bash
make build
make test-integration
make security-config
make COMPOSE=podman-compose security-up
python3 scripts/security-check.py --profile --grants
python3 scripts/observability-check.py --profile-trace "$TRACE_ID"
```

Set `TRACE_ID` to the trace printed by the smoke check. For rootless Podman configure
the socket as described in [testing](testing.md). The profile Scalar UI is on port
8083, the organization UI on port 8082, and Grafana on port 3000.

**Next task:** Provision a dedicated confidential `maritime-shipping-line` Keycloak
client with an independent secret and role `ORG_AUTHORIZATION_READER` scoped to
audience `maritime-organization-internal`. Support both fresh and existing local
realms without resets. Verify invalid credentials, wrong audience, missing role and
valid client credentials against the internal decision endpoint before adding the
bounded token cache, shared security, gateway and tenant-scoped shipping-line migration.
