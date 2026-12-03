-- Enabled flag for FR-10 totals (enabledAccounts in GET /api/admin/stats). Every existing account is enabled.
-- Disabling happens in Keycloak (ADR 0008, S6); S6 keeps this column in sync.
ALTER TABLE account ADD COLUMN enabled boolean NOT NULL DEFAULT true;
