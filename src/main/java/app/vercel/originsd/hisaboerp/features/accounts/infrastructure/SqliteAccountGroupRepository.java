package app.vercel.originsd.hisaboerp.features.accounts.infrastructure;

import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountNature;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite JDBC implementation of AccountGroupRepository.
 */
public final class SqliteAccountGroupRepository implements AccountGroupRepository {

    private static final String BASE_SELECT = """
            SELECT id, name, parent_id, nature, is_primary, affects_gross_profit, sort_order, is_system_default
            FROM account_groups
            """;

    private final TransactionManager transactionManager;

    public SqliteAccountGroupRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
    }

    @Override
    public List<AccountGroup> findAll() {
        String sql = BASE_SELECT + " ORDER BY sort_order, name";
        return transactionManager.executeReadOnly(conn -> {
            List<AccountGroup> result = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapRow(rs));
                }
            }
            return result;
        });
    }

    @Override
    public Optional<AccountGroup> findById(long id) {
        String sql = BASE_SELECT + " WHERE id = ?";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public Optional<AccountGroup> findByName(String name) {
        String sql = BASE_SELECT + " WHERE name = ? COLLATE NOCASE";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public AccountGroup create(String name, Long parentId, AccountNature nature, boolean affectsGrossProfit) {
        String sql = """
                INSERT INTO account_groups (name, parent_id, nature, is_primary, affects_gross_profit, sort_order, is_system_default)
                VALUES (?, ?, ?, 0, ?, 100, 0)
                """;
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name.trim());
                if (parentId != null) {
                    ps.setLong(2, parentId);
                } else {
                    ps.setNull(2, java.sql.Types.INTEGER);
                }
                ps.setString(3, nature.name());
                ps.setInt(4, affectsGrossProfit ? 1 : 0);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new AccountGroup(keys.getLong(1), name.trim(), parentId, nature, false, affectsGrossProfit, 100, false);
                }
            }
        });
    }

    @Override
    public void update(long groupId, String name, Long parentId, AccountNature nature, boolean affectsGrossProfit) {
        String sql = """
                UPDATE account_groups
                SET name = ?, parent_id = ?, nature = ?, affects_gross_profit = ?
                WHERE id = ? AND is_system_default = 0
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name.trim());
                if (parentId != null) {
                    ps.setLong(2, parentId);
                } else {
                    ps.setNull(2, java.sql.Types.INTEGER);
                }
                ps.setString(3, nature.name());
                ps.setInt(4, affectsGrossProfit ? 1 : 0);
                ps.setLong(5, groupId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void delete(long groupId) {
        String sql = "DELETE FROM account_groups WHERE id = ? AND is_system_default = 0";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, groupId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public int countChildGroups(long groupId) {
        String sql = "SELECT COUNT(*) FROM account_groups WHERE parent_id = ?";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    @Override
    public int countActiveLedgers(long groupId) {
        String sql = "SELECT COUNT(*) FROM ledgers WHERE group_id = ? AND is_active = 1";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    private AccountGroup mapRow(ResultSet rs) throws SQLException {
        long parentRaw = rs.getLong("parent_id");
        Long parentId = rs.wasNull() ? null : parentRaw;
        return new AccountGroup(
                rs.getLong("id"),
                rs.getString("name"),
                parentId,
                AccountNature.valueOf(rs.getString("nature")),
                rs.getInt("is_primary") == 1,
                rs.getInt("affects_gross_profit") == 1,
                rs.getInt("sort_order"),
                rs.getInt("is_system_default") == 1
        );
    }
}
