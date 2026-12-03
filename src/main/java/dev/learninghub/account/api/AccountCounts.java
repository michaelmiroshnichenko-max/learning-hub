package dev.learninghub.account.api;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

/**
 * Totals over all accounts for the admin module only (FR-10, architecture section 2). Returns counts, never rows,
 * and takes no owner id, so no single account can be singled out (FR-9).
 */
@ApplicationScoped
public class AccountCounts {

    private final EntityManager entityManager;

    public AccountCounts(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public long accounts() {
        return count("SELECT count(*) FROM account");
    }

    public long enabledAccounts() {
        return count("SELECT count(*) FROM account WHERE enabled");
    }

    private long count(String sql) {
        return ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue();
    }
}
