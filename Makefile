.DEFAULT_GOAL := help
COMPOSE ?= docker compose
MVN = cd backend && ./mvnw --batch-mode --no-transfer-progress
INFRA = postgres prometheus collector loki tempo grafana
JAR = backend/services/shipping-line-service/target/shipping-line-service-0.1.0-SNAPSHOT.jar

.PHONY: help doctor build test-unit test-integration infra-up infra-down infra-status infra-logs up run-service observability-check

help:
	@printf '%s\n' \
	  'doctor               Check local tools' \
	  'build                Package the backend and run unit tests' \
	  'test-unit            Run backend unit tests without infrastructure' \
	  'test-integration     Run local PostgreSQL integration tests with Testcontainers' \
	  'infra-up             Start Compose infrastructure for IDE development' \
	  'infra-down           Stop the Compose stack and preserve volumes' \
	  'infra-status         Show Compose services' \
	  'infra-logs           Follow Compose logs' \
	  'security-config      Generate local-only Keycloak and organization credentials' \
	  'security-up          Start the optional identity and organization services' \
	  'security-down        Stop identity and organization services and preserve data' \
	  'security-check       Verify Keycloak login and organization access locally' \
	  'profile-check        Verify provisioning and live profile membership checks' \
	  'shipping-client-check Verify scoped client credentials and collaboration decisions' \
	  'up                   Build and start the full Compose development stack' \
	  'run-service          Build and run the service on the host' \
	  'observability-check  Verify metrics, logs, traces, correlation and provisioning'

doctor:
	@java -version
	@javac -version 2>&1 | awk '/^javac 25([. ]|$$)/ { good=1; print } END { if (!good) { print "A Java 25 JDK is required"; exit 1 } }'
	@$(MVN) --version
	@$(COMPOSE) version
	@python3 --version

build:
	$(MVN) package

test-unit:
	$(MVN) test

test-integration:
	$(MVN) -Plocal-integration verify

infra-up:
	$(COMPOSE) up -d $(INFRA)

infra-down:
	$(COMPOSE) down

infra-status:
	$(COMPOSE) ps

infra-logs:
	$(COMPOSE) logs --follow

up:
	$(COMPOSE) up -d --build

run-service: build
	java -jar $(JAR)

observability-check:
	python3 scripts/observability-check.py

SECURITY_COMPOSE = $(COMPOSE) -f compose.yaml -f compose.security.yaml
SECURITY_SETTINGS = MARITIME_SHIPPING_CLIENT_SECRET MARITIME_PROFILE_DB_PASSWORD MARITIME_ORGANIZATION_DB_PASSWORD MARITIME_KEYCLOAK_DB_PASSWORD MARITIME_KEYCLOAK_ADMIN_PASSWORD MARITIME_DEV_ADMIN_PASSWORD MARITIME_DEV_MEMBER_PASSWORD MARITIME_SERVICE_CLIENT_SECRET

.PHONY: security-config security-up security-down shipping-client-provision shipping-client-check

security-config:
	@umask 077; for key in $(SECURITY_SETTINGS); do \
	  if ! grep -q "^$$key=." .env 2>/dev/null; then \
	    value=$$(openssl rand -hex 32) || exit 1; printf '%s=%s\n' "$$key" "$$value" >> .env || exit 1; \
	  fi; \
	done

security-up: security-config
	$(COMPOSE) up -d $(INFRA)
	$(SECURITY_COMPOSE) run --rm security-databases
	$(SECURITY_COMPOSE) up -d --build keycloak organization user-profile
	$(MAKE) shipping-client-provision

security-down:
	$(SECURITY_COMPOSE) stop user-profile organization keycloak

.PHONY: security-check

security-check:
	python3 scripts/security-check.py

.PHONY: profile-check

profile-check:
	python3 scripts/security-check.py --profile


shipping-client-provision:
	$(SECURITY_COMPOSE) exec -T keycloak sh -s < scripts/provision-shipping-client.sh

shipping-client-check:
	python3 scripts/security-check.py --shipping-client
