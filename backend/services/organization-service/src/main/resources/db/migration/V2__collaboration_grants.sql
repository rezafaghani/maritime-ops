CREATE TABLE collaboration_grant (
    id uuid PRIMARY KEY,
    grantor uuid NOT NULL REFERENCES organization(id),
    recipient uuid NOT NULL REFERENCES organization(id),
    permission text NOT NULL CHECK (permission = 'VIEW_SHIPPING_LINE'),
    resource_type text NOT NULL CHECK (resource_type = 'SHIPPING_LINE'),
    resource_id uuid,
    valid_from timestamptz NOT NULL,
    valid_until timestamptz NOT NULL,
    created_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    revoked_by varchar(255),
    revoked_at timestamptz,
    CHECK (grantor <> recipient),
    CHECK (valid_until > valid_from),
    CHECK ((revoked_by IS NULL) = (revoked_at IS NULL))
);

CREATE INDEX collaboration_grant_lookup ON collaboration_grant
    (grantor, recipient, permission, resource_type, resource_id)
    WHERE revoked_at IS NULL;
