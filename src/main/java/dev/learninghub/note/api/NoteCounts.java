package dev.learninghub.note.api;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

/**
 * Totals over all users for the admin module only (FR-10, architecture section 2). These are the only note
 * queries without an owner filter: they return counts, never rows, and take no owner id (FR-9).
 */
@ApplicationScoped
public class NoteCounts {

    private final EntityManager entityManager;

    public NoteCounts(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public long notes() {
        return count("SELECT count(n) FROM Note n");
    }

    public long tags() {
        return count("SELECT count(t) FROM Tag t");
    }

    private long count(String jpql) {
        return entityManager.createQuery(jpql, Long.class).getSingleResult();
    }
}
