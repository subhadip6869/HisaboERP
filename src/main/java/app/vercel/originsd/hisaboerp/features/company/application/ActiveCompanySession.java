package app.vercel.originsd.hisaboerp.features.company.application;

import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.ConnectionManager;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Holds the runtime database services bound to the currently active company (.hisabo).
 */
public final class ActiveCompanySession implements AutoCloseable {

    private final CompanyProfile profile;
    private final Path companyDirectory;
    private final Path databaseFile;
    private final ConnectionManager connectionManager;
    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public ActiveCompanySession(
            CompanyProfile profile,
            Path companyDirectory,
            Path databaseFile,
            ConnectionManager connectionManager,
            TransactionManager transactionManager,
            AuditLogService auditLogService
    ) {
        this.profile = Objects.requireNonNull(profile);
        this.companyDirectory = Objects.requireNonNull(companyDirectory);
        this.databaseFile = Objects.requireNonNull(databaseFile);
        this.connectionManager = Objects.requireNonNull(connectionManager);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public CompanyProfile getProfile() {
        return profile;
    }

    public Path getCompanyDirectory() {
        return companyDirectory;
    }

    public Path getDatabaseFile() {
        return databaseFile;
    }

    public ConnectionManager getConnectionManager() {
        return connectionManager;
    }

    public TransactionManager getTransactionManager() {
        return transactionManager;
    }

    public AuditLogService getAuditLogService() {
        return auditLogService;
    }

    @Override
    public void close() {
        connectionManager.close();
    }
}
