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
