CREATE TABLE user_profile (
    issuer text NOT NULL,
    subject varchar(255) NOT NULL,
    display_name varchar(120) NOT NULL CHECK (btrim(display_name) <> ''),
    active boolean NOT NULL,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    language varchar(35) NOT NULL DEFAULT 'en',
    time_zone varchar(64) NOT NULL DEFAULT 'UTC',
    default_organization uuid,
    notifications_enabled boolean NOT NULL DEFAULT false,
    theme varchar(8) NOT NULL DEFAULT 'SYSTEM' CHECK (theme IN ('SYSTEM','LIGHT','DARK')),
    PRIMARY KEY (issuer, subject)
);
