CREATE TABLE shipping_line (
    id uuid PRIMARY KEY,
    code varchar(12) NOT NULL,
    name varchar(160) NOT NULL,
    contact_email varchar(254),
    contact_phone varchar(32),
    status varchar(8) NOT NULL,
    version bigint NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uq_shipping_line_code UNIQUE (code),
    CONSTRAINT ck_shipping_line_code CHECK (code ~ '^[A-Z0-9]{2,12}$'),
    CONSTRAINT ck_shipping_line_name CHECK (btrim(name) <> ''),
    CONSTRAINT ck_shipping_line_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_shipping_line_version CHECK (version >= 0)
);
