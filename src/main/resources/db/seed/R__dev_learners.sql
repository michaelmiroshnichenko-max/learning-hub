-- Test profile only (quarkus.flyway.locations); dev mode uses db/dev-seed. Never enabled in production.
-- Accounts of the realm users the tests sign in with (src/dev/keycloak/learning-hub-realm.json, ADR 0008).
-- subject = fixed realm user id; account.id differs on purpose, so code that uses the subject as owner id fails.
-- Must match dev.learninghub.TestUser (SeedLocationTest). dave has no account on purpose (401 test).
INSERT INTO account (id, login, subject) VALUES
    ('7e570000-0000-4000-8000-0000000a11ce', 'alice', 'a11ce000-0000-4000-8000-000000000001'),
    ('7e570000-0000-4000-8000-000000000b0b', 'bob',   'b0b00000-0000-4000-8000-000000000002'),
    ('7e570000-0000-4000-8000-00000ca201aa', 'carol', 'ca201000-0000-4000-8000-000000000003')
ON CONFLICT DO NOTHING;
