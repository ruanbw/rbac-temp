package com.rbac.config;

import com.rbac.common.security.AdminGuardLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Serialises the admin-count invariant with a MySQL row lock.
 * <p>
 * MySQL has no transaction-level advisory lock. The single row in {@code sys_admin_guard} is
 * locked with {@code SELECT ... FOR UPDATE}, so the database releases it at COMMIT/ROLLBACK.
 * There is exactly one row and one acquisition order, so this cannot deadlock here.
 * <p>
 * Acquire it as the first statement of any transaction that changes a user's role set or its
 * enabled state, before any row lock. Implementations must fail when called outside a
 * transaction, because the lock is supposed to be released by the transaction commit.
 */
@Component
public class MysqlAdminGuardLock implements AdminGuardLock {

    private static final String LOCK_SQL =
            "SELECT id FROM sys_admin_guard WHERE id = 1 FOR UPDATE";

    private final JdbcTemplate jdbc;

    public MysqlAdminGuardLock(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void acquire() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "AdminGuardLock must be acquired inside a transaction; otherwise the lock is "
                            + "released before the write it is meant to protect");
        }
        // queryForObject fails loudly when the seed row is missing: no row means no lock.
        jdbc.queryForObject(LOCK_SQL, Long.class);
    }
}
