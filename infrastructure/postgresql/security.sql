\set ON_ERROR_STOP on
\getenv organization_password MARITIME_ORGANIZATION_DB_PASSWORD
\getenv keycloak_password MARITIME_KEYCLOAK_DB_PASSWORD

SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', 'maritime_organization', :'organization_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'maritime_organization') \gexec
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', 'maritime_keycloak', :'keycloak_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'maritime_keycloak') \gexec
SELECT 'CREATE DATABASE maritime_organization OWNER maritime_organization'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'maritime_organization') \gexec
SELECT 'CREATE DATABASE maritime_keycloak OWNER maritime_keycloak'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'maritime_keycloak') \gexec
REVOKE CONNECT ON DATABASE maritime_organization FROM PUBLIC;
REVOKE CONNECT ON DATABASE maritime_keycloak FROM PUBLIC;
REVOKE CONNECT ON DATABASE shipping_line FROM PUBLIC;

\getenv profile_password MARITIME_PROFILE_DB_PASSWORD
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', 'maritime_user_profile', :'profile_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'maritime_user_profile') \gexec
SELECT 'CREATE DATABASE maritime_user_profile OWNER maritime_user_profile'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'maritime_user_profile') \gexec
REVOKE CONNECT ON DATABASE maritime_user_profile FROM PUBLIC;
