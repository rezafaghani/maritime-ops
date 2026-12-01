CREATE TABLE organization (
    id uuid PRIMARY KEY,
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    type varchar(30) NOT NULL CHECK (type IN (
        'SHIPPING_LINE', 'PORT_OPERATOR', 'TERMINAL_OPERATOR', 'LOGISTICS_PROVIDER',
        'FREIGHT_FORWARDER', 'SHIPPING_AGENT', 'CUSTOMER'
    )),
    active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE membership (
    id uuid PRIMARY KEY,
    organization_id uuid NOT NULL REFERENCES organization(id),
    subject varchar(255) NOT NULL CHECK (btrim(subject) <> ''),
    role varchar(32) NOT NULL CHECK (role IN (
        'ORGANIZATION_ADMIN', 'SHIPPING_LINE_ADMIN', 'PORT_ADMIN', 'TERMINAL_OPERATOR',
        'FLEET_MANAGER', 'VESSEL_OPERATOR', 'LOGISTICS_COORDINATOR', 'GATE_OPERATOR',
        'ORGANIZATION_AUDITOR', 'CUSTOMER'
    )),
    status varchar(12) NOT NULL CHECK (status IN ('INVITED', 'ACTIVE', 'REVOKED')),
    valid_from timestamptz NOT NULL,
    valid_until timestamptz NOT NULL,
    CHECK (valid_until > valid_from)
);

CREATE UNIQUE INDEX one_live_membership_per_subject
    ON membership (organization_id, subject) WHERE status <> 'REVOKED';
CREATE INDEX memberships_by_subject ON membership (subject, organization_id) WHERE status = 'ACTIVE';
