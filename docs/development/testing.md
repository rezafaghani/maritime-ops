# Backend development and tests

The pinned build uses Maven 3.9.16 with Apache Maven Wrapper 3.3.4, Java 25,
and Spring Boot 4.2.0. Boot manages Spring Framework 7.1.0, Hibernate 7.4.15.Final,
Flyway 12.11.0, Micrometer 1.18.0, Testcontainers 2.0.5 and JaCoCo 0.8.16.

`make test-unit` runs the service's domain tests without infrastructure. `make build`
packages the service and runs the same tests. See
`backend/services/shipping-line-service/target/site/jacoco/` for the unit coverage report.
GitHub Actions runs the package lifecycle with Surefire and archives unit reports.
The local-only profile adds Failsafe for `*IT` tests.

`make test-integration` starts a disposable PostgreSQL container and tests the real
HTTP server, Flyway schema, concurrent duplicate registration and lifecycle with ETags.
For rootless Podman on Linux, first start its socket and set the endpoint:

```bash
systemctl --user start podman.socket
export DOCKER_HOST="unix://${XDG_RUNTIME_DIR}/podman/podman.sock"
export TESTCONTAINERS_RYUK_DISABLED=true
make test-integration
```

The suite explicitly stops its test database. If the suite is terminated abruptly on
rootless Podman, inspect containers and clean up its residual test database if present.
Use `make COMPOSE=podman-compose up` for the local Compose stack when using Podman.
