package app.vercel.originsd.hisaboerp.core.database;

import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogEntry;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseKernelTest {

    @TempDir
    Path tempDir;

    @Test
    void migratesV1SchemaAndEnablesWalAndForeignKeys() {
        Path dbFile = tempDir.resolve("10000").resolve("company.hisabo");

        MigrateResult result = FlywayMigrationRunner.migrate(dbFile);
        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(1);

        try (ConnectionManager cm = new ConnectionManager(dbFile)) {
            TransactionManager tm = new TransactionManager(cm);
            tm.executeReadOnly(conn -> {
                try (Statement st = conn.createStatement()) {
                    try (ResultSet rs = st.executeQuery("PRAGMA journal_mode;")) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getString(1)).isEqualToIgnoringCase("wal");
                    }
                    try (ResultSet rs = st.executeQuery("PRAGMA foreign_keys;")) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getInt(1)).isEqualTo(1);
                    }
                    Set<String> tables = new HashSet<>();
                    try (ResultSet rs = st.executeQuery(
                            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) {
                        while (rs.next()) {
                            tables.add(rs.getString(1));
                        }
                    }
                    assertThat(tables).contains(
                            "company_profile", "account_groups", "cost_centres", "ledgers",
                            "voucher_types", "units_of_measure", "stock_groups", "stock_categories",
                            "godowns", "stock_items", "vouchers", "voucher_entries",
                            "voucher_inventory_entries", "gst_details", "audit_logs"
                    );
                }
                return null;
            });
        }
    }

    @Test
    void rollsBackTransactionAtomicallyOnFailureAndCommitsOnSuccess() {
        Path dbFile = tempDir.resolve("10001").resolve("company.hisabo");
        FlywayMigrationRunner.migrate(dbFile);

        try (ConnectionManager cm = new ConnectionManager(dbFile)) {
            TransactionManager tm = new TransactionManager(cm);
            AuditLogService auditService = new AuditLogService(tm);

            assertThatThrownBy(() -> tm.executeVoidInTransaction(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO account_groups (name, nature, is_primary) VALUES (?, ?, ?)")) {
                    ps.setString(1, "Rollback Group");
                    ps.setString(2, "ASSET");
                    ps.setInt(3, 1);
                    ps.executeUpdate();
                }
                auditService.record(conn, "ACCOUNT_GROUP", 1L, AuditAction.CREATE, null, "{}", "Should roll back");
                throw new IllegalStateException("Simulated failure");
            })).isInstanceOf(IllegalStateException.class);

            int countAfterRollback = tm.executeReadOnly(conn -> {
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM account_groups")) {
                    rs.next();
                    return rs.getInt(1);
                }
            });
            assertThat(countAfterRollback).isZero();

            tm.executeVoidInTransaction(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO account_groups (name, nature, is_primary) VALUES (?, ?, ?)")) {
                    ps.setString(1, "Current Assets");
                    ps.setString(2, "ASSET");
                    ps.setInt(3, 1);
                    ps.executeUpdate();
                }
                auditService.record(conn, "ACCOUNT_GROUP", 1L, AuditAction.CREATE, null, "{\"name\":\"Current Assets\"}", "Seeded");
            });

            List<AuditLogEntry> logs = auditService.findByEntity("ACCOUNT_GROUP", 1L);
            assertThat(logs).hasSize(1);
            assertThat(logs.getFirst().action()).isEqualTo(AuditAction.CREATE);
        }
    }
}
