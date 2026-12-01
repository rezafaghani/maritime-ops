# Contributing to MaritimeOps

Read [AGENTS.md](AGENTS.md) for architecture and CI rules. Open a focused change with
behavior tests and update any affected OpenAPI contracts, migrations, telemetry or docs.
Write code, documentation and commit messages in English.

Run `make test-unit` and `make build`. Run the relevant local integration and telemetry
checks before marking a service change complete. Use synthetic records, keep `.env`
private and include the actual results in review notes.
