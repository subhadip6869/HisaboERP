package app.vercel.originsd.hisaboerp.features.company.application;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.ConnectionManager;
import app.vercel.originsd.hisaboerp.core.database.FlywayMigrationRunner;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CompanySeeder;
import app.vercel.originsd.hisaboerp.features.company.domain.ActiveCompanyChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeaturesChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyRepository;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanySummary;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Manages company creation, local folder discovery, opening/switching, shutting, and active session lifecycle.
 */
public final class CompanyService {

    private static final Logger LOGGER = Logger.getLogger(CompanyService.class.getName());
    public static final String DB_FILE_NAME = "company.sqlite";

    private final AppConfigService configService;
    private final CompanyRepository companyRepository;
    private final CompanySeeder companySeeder;
    private final EventBus eventBus;

    private ActiveCompanySession activeSession;

    public CompanyService(
            AppConfigService configService,
            CompanyRepository companyRepository,
            CompanySeeder companySeeder,
            EventBus eventBus
    ) {
        this.configService = Objects.requireNonNull(configService);
        this.companyRepository = Objects.requireNonNull(companyRepository);
        this.companySeeder = Objects.requireNonNull(companySeeder);
        this.eventBus = Objects.requireNonNull(eventBus);
    }

    /**
     * Creates a new local company in its own numbered directory (e.g. 10000/company.hisabo),
     * runs Flyway migrations, seeds the 28 Account Groups + Cash + P&L + Voucher Types, and opens it.
     */
    public ActiveCompanySession createCompany(
            String name,
            String stateName,
            String stateCode,
            String gstin,
            LocalDate financialYearStart
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Company name must not be blank.");
        }
        Path dataRoot = configService.getCompanyDataDirectory();
        String code = allocateNextCompanyCode(dataRoot);
        Path companyDir = dataRoot.resolve(code);
        Path dbFile = companyDir.resolve(DB_FILE_NAME);

        try {
            FlywayMigrationRunner.migrate(dbFile);

            ConnectionManager cm = new ConnectionManager(dbFile);
            TransactionManager tm = new TransactionManager(cm);
            AuditLogService auditService = new AuditLogService(tm);

            CompanyProfile profile = new CompanyProfile(
                    1L, code, name.trim(), name.trim(), "",
                    stateName == null || stateName.isBlank() ? "West Bengal" : stateName.trim(),
                    stateCode == null || stateCode.isBlank() ? "19" : stateCode.trim(),
                    "", "", "", gstin, "",
                    financialYearStart, financialYearStart,
                    "₹", "INR", 2,
                    true, true, false, false
            );

            tm.executeVoidInTransaction(conn -> {
                companyRepository.insert(conn, profile);
                companySeeder.seedDefaults(conn);
                auditService.record(
                        conn, "COMPANY", 1L, AuditAction.CREATE,
                        null, "{\"code\":\"" + code + "\",\"name\":\"" + profile.name() + "\"}",
                        "Created company " + profile.name()
                );
            });

            return activateSession(profile, companyDir, dbFile, cm, tm, auditService);
        } catch (RuntimeException ex) {
            cleanupFailedCompanyDir(companyDir, dbFile);
            throw ex;
        }
    }

    private void cleanupFailedCompanyDir(Path companyDir, Path dbFile) {
        try {
            Files.deleteIfExists(dbFile);
            Files.deleteIfExists(companyDir);
        } catch (IOException ignored) {
            // Best-effort cleanup of failed company initialization
        }
    }

    /**
     * Discovers all valid local company folders under the configured data directory.
     */
    public List<CompanySummary> discoverCompanies() {
        Path dataRoot = configService.getCompanyDataDirectory();
        if (!Files.isDirectory(dataRoot)) {
            return List.of();
        }
        List<CompanySummary> companies = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(dataRoot)) {
            dirs.filter(Files::isDirectory).forEach(dir -> {
                Path dbFile = dir.resolve(DB_FILE_NAME);
                if (Files.isRegularFile(dbFile)) {
                    readSummary(dir, dbFile).ifPresent(companies::add);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Failed to scan company data directory: " + dataRoot, e);
        }
        companies.sort(Comparator.comparing(CompanySummary::companyCode));
        return companies;
    }

    public ActiveCompanySession openCompany(Path companyDirectory) {
        Path dbFile = companyDirectory.resolve(DB_FILE_NAME);
        if (!Files.exists(dbFile)) {
            throw new IllegalArgumentException("Database file not found: " + dbFile);
        }
        FlywayMigrationRunner.migrate(dbFile);

        ConnectionManager cm = new ConnectionManager(dbFile);
        TransactionManager tm = new TransactionManager(cm);
        AuditLogService auditService = new AuditLogService(tm);

        CompanyProfile profile = tm.executeReadOnly(conn -> companyRepository.findProfile(conn)
                .orElseThrow(() -> new IllegalStateException("Invalid company database: missing company_profile")));

        return activateSession(profile, companyDirectory, dbFile, cm, tm, auditService);
    }

    public void shutActiveCompany() {
        if (activeSession != null) {
            activeSession.close();
            activeSession = null;
            eventBus.publish(new ActiveCompanyChangedEvent(null));
        }
    }

    /**
     * Permanently deletes a local company folder. Shuts it first if it is currently active.
     */
    public void deleteCompany(Path companyDirectory) {
        Objects.requireNonNull(companyDirectory, "companyDirectory");
        Path normalized = companyDirectory.toAbsolutePath().normalize();
        if (activeSession != null && activeSession.getCompanyDirectory().toAbsolutePath().normalize().equals(normalized)) {
            shutActiveCompany();
        }
        try (Stream<Path> walk = Files.walk(normalized)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to delete " + path, e);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Failed to delete company directory: " + normalized, e);
        }
    }

    public Optional<ActiveCompanySession> getActiveSession() {
        return Optional.ofNullable(activeSession);
    }

    public CompanyProfile updateActiveCompany(String name, String stateName, String stateCode, String gstin) {
        if (activeSession == null) {
            throw new IllegalStateException("No active company is open to update.");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Company name must not be blank.");
        }
        CompanyProfile current = activeSession.getProfile();
        CompanyProfile updated = new CompanyProfile(
                current.id(),
                current.companyCode(),
                name.trim(),
                name.trim(),
                current.address(),
                stateName == null || stateName.isBlank() ? current.stateName() : stateName.trim(),
                stateCode == null || stateCode.isBlank() ? current.stateCode() : stateCode.trim(),
                current.pincode(),
                current.phone(),
                current.email(),
                gstin,
                current.pan(),
                current.financialYearStart(),
                current.booksBeginningFrom(),
                current.baseCurrencySymbol(),
                current.baseCurrencyName(),
                current.decimalPlaces(),
                current.enableInventory(),
                current.enableGst(),
                current.enableTds(),
                current.enableCostCentres()
        );
        activeSession.getTransactionManager().executeVoidInTransaction(conn -> {
            companyRepository.update(conn, updated);
            activeSession.getAuditLogService().record(
                    conn, "COMPANY", 1L, AuditAction.UPDATE,
                    "{\"name\":\"" + current.name() + "\"}",
                    "{\"name\":\"" + updated.name() + "\"}",
                    "Updated company profile"
            );
        });
        activeSession = new ActiveCompanySession(
                updated,
                activeSession.getCompanyDirectory(),
                activeSession.getDatabaseFile(),
                activeSession.getConnectionManager(),
                activeSession.getTransactionManager(),
                activeSession.getAuditLogService()
        );
        eventBus.publish(new ActiveCompanyChangedEvent(updated));
        return updated;
    }

    public CompanyProfile updateCompanyFeatures(
            boolean enableInventory,
            boolean enableGst,
            boolean enableTds,
            boolean enableCostCentres
    ) {
        if (activeSession == null) {
            throw new IllegalStateException("No active company is open.");
        }
        CompanyFeatures cur = CompanyFeatures.fromProfile(activeSession.getProfile());
        return updateCompanyFeatures(new CompanyFeatures(
                cur.enableBillByBill(), enableCostCentres, cur.enableCreditLimitChecks(), cur.enableBankingBrs(),
                enableInventory, cur.integrateAccountsWithInventory(), cur.enableMultipleGodowns(),
                cur.enableAlternateUnits(), cur.enableSeparateDiscountCol(), cur.blockNegativeStock(),
                enableGst, cur.gstin(), cur.gstRegType(), cur.stateCode(), cur.stateName(), cur.gstPeriodicity(),
                enableTds, cur.tdsTan(), cur.tdsDeductorType()
        ));
    }

    public CompanyProfile updateCompanyFeatures(CompanyFeatures f) {
        if (activeSession == null) {
            throw new IllegalStateException("No active company is open.");
        }
        Objects.requireNonNull(f, "features must not be null");
        String cleanGstin = f.gstin() == null ? null : f.gstin().trim().toUpperCase();
        String stateCode = f.stateCode();
        String stateName = f.stateName();
        if (f.enableGst() && cleanGstin != null && !cleanGstin.isBlank()) {
            var parsed = GstinValidator.inspect(cleanGstin);
            if (!parsed.formatValid()) {
                throw new IllegalArgumentException("Invalid 15-character GSTIN format.");
            }
            stateCode = parsed.stateCode();
            if (parsed.stateName() != null && !parsed.stateName().isBlank()) {
                stateName = parsed.stateName();
            }
        }
        String cleanTan = f.tdsTan() == null ? null : f.tdsTan().trim().toUpperCase();
        if (f.enableTds() && cleanTan != null && !cleanTan.isBlank()) {
            if (!cleanTan.matches("^[A-Z]{4}[0-9]{5}[A-Z]$")) {
                throw new IllegalArgumentException("Invalid Company TAN format. Expected 10 characters like DELM12345E.");
            }
        }

        CompanyProfile current = activeSession.getProfile();
        CompanyProfile updated = new CompanyProfile(
                current.id(),
                current.companyCode(),
                current.name(),
                current.mailingName(),
                current.address(),
                stateName,
                stateCode,
                current.pincode(),
                current.phone(),
                current.email(),
                cleanGstin,
                current.pan(),
                current.financialYearStart(),
                current.booksBeginningFrom(),
                current.baseCurrencySymbol(),
                current.baseCurrencyName(),
                current.decimalPlaces(),
                f.enableInventory(),
                f.enableGst(),
                f.enableTds(),
                f.enableCostCentres(),
                f.enableBillByBill(),
                f.enableCreditLimitChecks(),
                f.enableBankingBrs(),
                f.integrateAccountsWithInventory(),
                f.enableMultipleGodowns(),
                f.enableAlternateUnits(),
                f.enableSeparateDiscountCol(),
                f.blockNegativeStock(),
                f.gstRegType(),
                f.gstPeriodicity(),
                cleanTan,
                f.tdsDeductorType()
        );
        activeSession.getTransactionManager().executeVoidInTransaction(conn -> {
            companyRepository.update(conn, updated);
            activeSession.getAuditLogService().record(
                    conn, "COMPANY_FEATURES", 1L, AuditAction.UPDATE,
                    null,
                    "{\"inventory\":" + f.enableInventory() + ",\"gst\":" + f.enableGst()
                            + ",\"tds\":" + f.enableTds() + ",\"costCentres\":" + f.enableCostCentres()
                            + ",\"billByBill\":" + f.enableBillByBill() + ",\"creditLimit\":" + f.enableCreditLimitChecks()
                            + ",\"banking\":" + f.enableBankingBrs() + "}",
                    "Updated company features for " + updated.name()
            );
        });
        activeSession = new ActiveCompanySession(
                updated,
                activeSession.getCompanyDirectory(),
                activeSession.getDatabaseFile(),
                activeSession.getConnectionManager(),
                activeSession.getTransactionManager(),
                activeSession.getAuditLogService()
        );
        eventBus.publish(new CompanyFeaturesChangedEvent(CompanyFeatures.fromProfile(updated)));
        return updated;
    }

    public String allocateNextCompanyCode(Path dataRoot) {
        int maxCode = 9999;
        if (Files.isDirectory(dataRoot)) {
            try (Stream<Path> dirs = Files.list(dataRoot)) {
                for (Path p : dirs.filter(Files::isDirectory).toList()) {
                    String folderName = p.getFileName().toString();
                    if (folderName.matches("\\d+")) {
                        int val = Integer.parseInt(folderName);
                        if (val > maxCode) {
                            maxCode = val;
                        }
                    }
                }
            } catch (IOException ignored) {
                // Fallback to 10000
            }
        }
        return String.valueOf(maxCode + 1);
    }

    private Optional<CompanySummary> readSummary(Path dir, Path dbFile) {
        try (ConnectionManager cm = new ConnectionManager(dbFile);
             Connection conn = cm.openConnection()) {
            return companyRepository.findProfile(conn).map(p -> new CompanySummary(
                    p.companyCode(),
                    p.name(),
                    p.financialYearStart(),
                    p.stateName(),
                    p.gstin(),
                    dir,
                    dbFile
            ));
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Failed to read company profile from " + dbFile, ex);
            return Optional.empty();
        }
    }

    private ActiveCompanySession activateSession(
            CompanyProfile profile,
            Path companyDir,
            Path dbFile,
            ConnectionManager cm,
            TransactionManager tm,
            AuditLogService auditService
    ) {
        if (activeSession != null) {
            activeSession.close();
        }
        activeSession = new ActiveCompanySession(profile, companyDir, dbFile, cm, tm, auditService);
        configService.setLastCompanyCode(profile.companyCode());
        eventBus.publish(new ActiveCompanyChangedEvent(profile));
        return activeSession;
    }
}
