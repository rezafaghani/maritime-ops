# Identity and organization authorization

Keycloak 26.8.2 owns credentials and issues signed JWT access tokens. The local issuer is
`http://127.0.0.1:8180/realms/maritime-ops`. Spring Security checks the signature, issuer,
audience `maritime-api`, and token timing. Containers fetch signing keys from Keycloak
over Compose DNS. The expected issuer stays the browser-facing URL.

The web, desktop, handheld and future mobile client registrations require authorization
code with PKCE S256 and have explicit redirect allowlists. Access tokens last five
minutes. The local confidential client is reserved for testing service authentication.
Client credentials carry no authority to administer or join organizations. Platform
administrators have the `PLATFORM_ADMIN` realm role. Organization roles live in
the organization database and are read when a request is made.

```mermaid
sequenceDiagram
    participant Client
    participant Keycloak
    participant Organizations
    participant Database
    Client->>Keycloak: Authorization code with PKCE S256
    Keycloak-->>Client: Signed access token
    Client->>Organizations: Bearer token and organization UUID
    Organizations->>Organizations: Validate issuer, audience, signature and expiry
    Organizations->>Database: Resolve active membership for subject and organization
    Database-->>Organizations: Role and validity of current membership
    Organizations-->>Client: Authorized resource or unavailable response
```

Platform administrators register, suspend and activate organizations and manage
administrator invitations. Active organization administrators can invite ordinary
members and revoke their memberships. Invitations use the Keycloak `sub`, never an email
address. Only the matching subject can accept an invitation during its validity window.
Expiry is exclusive. A revoked membership remains in history, and a new invitation
can then be issued. Revoke an expired invitation or membership before issuing its replacement.

Ordinary users can enumerate only their memberships' active organizations. Unauthorized
organization lookups return HTTP 404. The access endpoint resolves only the requesting
subject. Roles and membership are never obtained from organization headers. Suspension
or revocation affects subsequent requests even if the caller reuses the same JWT.
The initial API has no collaboration grants. Shipping-line requests still use the Phase 1
loopback-only registry while ownership migration and authorization are being implemented.

```bash
make security-config
make security-up
make security-check
```

The check signs in the two synthetic users through Keycloak and exercises invitation,
suspension and revocation without displaying credentials or tokens. Compose uses a
development realm with HTTP on loopback. Keep the untracked `.env` and database volume
together. Realm startup import runs only when the realm is absent. Update an existing
realm through its administration API or console rather than deleting it. Keycloak and
organization-service own separate login roles and databases. The provisioning command
uses the existing local PostgreSQL bootstrap account. The Phase 1 shipping-line account
still holds that bootstrap role until its dedicated runtime role is migrated.

Use a token obtained through a configured PKCE client for a direct local request:

```bash
curl -fsS -H "Authorization: Bearer ${MARITIME_ACCESS_TOKEN}" \
  http://127.0.0.1:8082/api/v1/organizations
```

The organization service is on port 8082. Its Swagger-compatible OpenAPI document and
Scalar UI are at `/openapi/organizations.yaml` and `/scalar.html`.
The gateway will replace direct local access in a subsequent increment.

## Collaboration grants

An active organization administrator can grant a receiving organization permission to
view a shipping line. The grant can cover one shipping-line UUID or shipping lines
owned by the granting organization. A receiver must already be an active member of
the receiving organization. A grant creates no membership, confers no write permission
and cannot be delegated by the receiving organization. A platform administrator needs
the same active organization administrator membership to grant access.

The internal decision endpoint is `POST /internal/v1/collaboration/decision`. It
expects a shipping-line service bearer token with the `maritime-organization-internal`
audience and the `ORG_AUTHORIZATION_READER` role. It independently verifies the
end-user token from `X-Maritime-Actor-Token` with the `maritime-api` audience.
The caller supplies the authenticated resource's authoritative owner UUID, recipient
UUID, `VIEW_SHIPPING_LINE`, `SHIPPING_LINE` and the resource UUID. After caller and
actor checks, a single PostgreSQL statement returns `{"allowed":true}` or
`{"allowed":false}`; its snapshot checks validity, both organizations and recipient
membership together. A concurrent decision can observe the last committed state at
statement start. Decisions started after revocation commits reject the grant. Consumers
must check each protected request and handle transport errors by denying access.

Creation and revocation retain subject IDs and timestamps. Publication of collaboration
grant lifecycle events and a transactional outbox belongs to Phase 2B. The internal
route is reserved for the confidential shipping-line client.

Run `make security-up` to provision the local client after Keycloak starts. For a
running stack whose Keycloak container already has the generated secret, rerun
`make shipping-client-provision`. The client is configured with only the internal
audience and the authorization reader role. Re-running provisioning preserves its
existing secret. The fresh realm and existing development realms use the same
provisioning path. The default local bootstrap account performs the setup, and the
shipping-line client itself has no realm administration privileges.

Run `make shipping-client-check` to exercise a real client-credentials token, reject
invalid credentials and a token from the general development client, and verify
access before and after the same grant is revoked. This check creates synthetic
organizations. The shipping-line service will use this endpoint after the token
client and tenant enforcement are added.
