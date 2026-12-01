# Shipping-line registry

A shipping line has an immutable UUID and code, an editable profile and an operational
status. Registration starts in ACTIVE. Operators can deactivate or reactivate with a
conditional PUT. Repeating the current state with its current ETag leaves the resource
version and timestamps unchanged. Each profile replacement clears omitted optional contacts.
Creation and last-change timestamps are stored in UTC and appear as ISO 8601 instants.

The registry uses an internal, project-defined code of 2 to 12 ASCII letters or digits.
The service canonicalizes codes to uppercase and PostgreSQL enforces registry-wide
uniqueness, including inactive records. These codes are independent of SCAC and
DCSA carrier identifiers. UN/LOCODE, ISO 6346, IMO, MMSI, AIS, UN/EDIFACT, IMDG,
SOLAS VGM and ISO country/currency subsets enter with their relevant domains.

Database uniqueness resolves concurrent registrations with one success and one HTTP 409.
A POST retry with an already registered code receives a conflict. Durable idempotency
keys and tenant-scoped ownership need design alongside authenticated commands.
Fleet, shipping agents, routes, organization associations and durable change history
are later capabilities.
