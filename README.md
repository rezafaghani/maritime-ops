# MaritimeOps

MaritimeOps is an Apache-2.0 maritime logistics and port operations platform. Phase 1
delivers one independently packaged microservice with its own PostgreSQL database.
It registers shipping lines, retrieves and lists them, replaces profiles, and changes
operational status. Phase 2A adds an optional Keycloak and organization membership stack.

## Local development on Linux

Install a Java 25 JDK, Docker with Compose v2, GNU Make, Python 3, curl, unzip and OpenSSL.
A Docker-compatible Podman socket can run the local integration suite. See
[development and testing](docs/development/testing.md) for rootless setup and CI policy.

The API, data and observability ports are bound to loopback. Phase 1 has a single registry
and no authentication. Use synthetic data and keep the stack on a trusted local machine.

```bash
umask 077
printf 'MARITIME_DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env  # First startup only
make doctor
make up
make infra-status
make observability-check
```

Keep the original `.env` when reusing the database volume. `make infra-down` stops the
stack and preserves data. The telemetry check creates one synthetic shipping line per run.

To run the service on the host from an IDE, start PostgreSQL and the observability
dependencies with `make infra-up`, export `MARITIME_DB_PASSWORD` from `.env`, and run
`make run-service` or launch `ShippingLineApplication`. Full Compose mode provides
Prometheus service discovery and Collector log tailing for the containerized service.

## Phase 2A identity and organization development

After creating the base `.env`, run `make security-config`, `make security-up` and
`make security-check`. This uses the existing PostgreSQL volume and provisions
independent databases for Keycloak, organization-service and user-profile-service. Run
`make profile-check` for the live profile authorization check. The legacy shipping-line
registry remains loopback-only while tenant ownership and the secure gateway are pending.
See the [authorization model and authenticated request example](docs/security/organizations.md).

## API and telemetry

| Resource | URL |
| --- | --- |
| Keycloak local realm | http://127.0.0.1:8180/realms/maritime-ops |
| User profile Scalar API reference | http://127.0.0.1:8083/scalar.html |
| Organization Scalar API reference | http://127.0.0.1:8082/scalar.html |
| Scalar interactive API reference | http://127.0.0.1:8080/scalar.html |
| Raw OpenAPI 3.1 contract | http://127.0.0.1:8080/openapi/shipping-lines.yaml |
| Shipping-line API | http://127.0.0.1:8080/api/v1/shipping-lines |
| Health | http://127.0.0.1:8080/actuator/health |
| Metrics | http://127.0.0.1:8080/actuator/prometheus |
| Grafana shipping-line dashboard | http://127.0.0.1:3000/d/maritime-shipping-line |
| Prometheus | http://127.0.0.1:9090 |
| Loki API | http://127.0.0.1:3100 |
| Tempo API | http://127.0.0.1:3200 |

Scalar loads its pinned, integrity-checked browser renderer from jsDelivr. The service
hosts the OpenAPI contract itself, so the raw contract works offline.

Register a synthetic line and copy the `Location` and `ETag` headers for subsequent operations.

```bash
api=http://127.0.0.1:8080
curl -i "$api/api/v1/shipping-lines" -H 'Content-Type: application/json' \
  -d '{"code":"DEMO1","profile":{"name":"Synthetic Ocean Line","contactEmail":"ops@example.test"}}'
curl -fsS "$api/api/v1/shipping-lines?page=0&size=20"
curl -i "$api<location-from-registration>"
curl -i -X PUT "$api<location-from-registration>/status" \
  -H 'Content-Type: application/json' -H 'If-Match: "0"' -d '{"status":"INACTIVE"}'
```

Read about [shipping-line rules](docs/domain/shipping-lines.md),
[architecture](docs/architecture/overview.md), [operating the stack](docs/runbooks/local-stack.md)
and [delivery milestones](ROADMAP.md).

## Backend container

```bash
docker build -f infrastructure/docker/shipping-line.Dockerfile -t maritimeops/shipping-line:0.1.0 .
```

The service image uses a Java 25 JRE and runs as an unprivileged user. The architecture
targets Kubernetes with Helm. Phase 2F adds the local Kind and Helm foundation. Phase 8 adds production-oriented operators and policy configuration. Keep the Phase 1 API and management endpoints local until the security
milestone is verified.
