-- Maps the OIDC token subject to an account (ADR 0008, "Subject mapping"). account.id stays the internal
-- owner id; every owner_id keeps referencing it. Must pass on an empty database and on one with account rows.
ALTER TABLE account ADD COLUMN subject text;

-- Rows created before this migration have no known subject. 'unmapped:<id>' is unique (id is unique) and can
-- never equal a Keycloak subject (a bare uuid), so such accounts get 401 until a real subject is set.
UPDATE account SET subject = 'unmapped:' || id::text WHERE subject IS NULL;

ALTER TABLE account ALTER COLUMN subject SET NOT NULL;
-- The unique index also serves the per-request lookup by subject (CurrentUser).
ALTER TABLE account ADD CONSTRAINT account_subject_uk UNIQUE (subject);
