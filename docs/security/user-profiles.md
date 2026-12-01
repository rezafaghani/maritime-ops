# User profile ownership

The user-profile service owns database `maritime_user_profile` and uses a separate
login role. Keycloak retains identity, credentials and account lifecycle. JWTs must
come from the configured issuer, include the `maritime-api` audience and carry an
authorized public client identifier. The immutable issuer and subject identify one
private profile. Neither is read from the body, query or identity headers.

The first authenticated PUT to `/api/v1/users/me` supplies `displayName` and
`active: true`, with the version omitted. PostgreSQL's composite primary key and
insert-on-conflict serialize competing first writes. An exact repeated request
returns the existing initial version. A conflicting initial write receives HTTP 409.
Subsequent profile and preferences updates use the most recently read version, which
is shared between the two representations. Deactivation hides preferences until the
owner reactivates the profile with its current version.

The profile service forwards the validated end-user token only to its configured
organization endpoint, because that endpoint accepts the same audience and resolves
membership for that subject. The lookup is bounded by one second for connection and
two seconds for response, and decisions are uncached. A confirmed missing membership
rejects default-organization updates and suppresses a previously saved default on
reads. A dependency failure returns HTTP 503. Membership can change between the
remote check and the local write. The next preference read revalidates the stored
value, and the preference itself conveys no permission.

Run `make profile-check` after `make security-config` and `make security-up`. The
check exercises PKCE, profile provisioning, live preference validation and same-token
revocation, and prints the trace ID of a profile-to-organization request. The service
exposes health and metrics on port 8083. The Grafana dashboard UID is
`maritime-user-profile`. The membership availability alert fires after at least
three HTTP 503 preference responses in five minutes sustained for one minute.

Verify the reported trace ID through the centralized telemetry stack:

```bash
python3 scripts/observability-check.py --profile-trace "$TRACE_ID"
```
