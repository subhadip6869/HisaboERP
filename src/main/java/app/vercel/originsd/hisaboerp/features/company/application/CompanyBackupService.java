package app.vercel.originsd.hisaboerp.features.company.application;

import app.vercel.originsd.hisaboerp.core.database.ConnectionManager;
import app.vercel.originsd.hisaboerp.core.database.FlywayMigrationRunner;
import app.vercel.originsd.hisaboerp.features.company.domain.BackupManifest;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Creates portable .hbk (ZIP) company backups with SHA-256 manifests and restores them offline.
 */
public final class CompanyBackupService {

    private static final String MANIFEST_ENTRY = "manifest.properties";
    private static final String DB_FILE_NAME = "company.sqlite";

    private final SqliteCompanyRepository companyRepository;

    public CompanyBackupService(SqliteCompanyRepository companyRepository) {
        this.companyRepository = Objects.requireNonNull(companyRepository);
    }

    /**
     * Checkpoints the SQLite WAL, computes SHA-256, and writes a portable .hbk ZIP archive.
     */
    public BackupManifest createBackup(Path companyDirectory, Path targetHbkFile) {
        Objects.requireNonNull(companyDirectory, "companyDirectory");
        Objects.requireNonNull(targetHbkFile, "targetHbkFile");

        Path dbFile = companyDirectory.resolve(DB_FILE_NAME);
        if (!Files.exists(dbFile)) {
            throw new IllegalArgumentException("Company database not found: " + dbFile);
        }

        CompanyProfile profile;
        try (ConnectionManager cm = new ConnectionManager(dbFile);
             Connection conn = cm.openConnection()) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA wal_checkpoint(TRUNCATE);");
            }
            profile = companyRepository.findProfile(conn)
                    .orElseThrow(() -> new IllegalStateException("Missing company_profile in " + dbFile));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to prepare company database for backup", e);
        }

        try {
            if (targetHbkFile.getParent() != null) {
                Files.createDirectories(targetHbkFile.getParent());
            }
            String sha256 = computeSha256(dbFile);
            BackupManifest manifest = new BackupManifest(
                    profile.companyCode(),
                    profile.name(),
                    DB_FILE_NAME,
                    sha256,
                    Instant.now()
            );

            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(targetHbkFile))) {
                zos.putNextEntry(new ZipEntry(MANIFEST_ENTRY));
                zos.write(serializeManifest(manifest));
                zos.closeEntry();

                zos.putNextEntry(new ZipEntry(DB_FILE_NAME));
                Files.copy(dbFile, zos);
                zos.closeEntry();
            }
            return manifest;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create .hbk backup at " + targetHbkFile, e);
        }
    }

    /**
     * Verifies manifest and SHA-256 checksum inside a .hbk archive and restores into targetCompanyDirectory.
     */
    public CompanyProfile restoreBackup(Path hbkFile, Path targetCompanyDirectory) {
        Objects.requireNonNull(hbkFile, "hbkFile");
        Objects.requireNonNull(targetCompanyDirectory, "targetCompanyDirectory");
        if (!Files.exists(hbkFile)) {
            throw new IllegalArgumentException("Backup file does not exist: " + hbkFile);
        }

        try {
            Files.createDirectories(targetCompanyDirectory);
            Path targetDb = targetCompanyDirectory.resolve(DB_FILE_NAME);
            Properties manifestProps = null;
            boolean dbExtracted = false;

            try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(hbkFile))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (MANIFEST_ENTRY.equals(entry.getName())) {
                        manifestProps = new Properties();
                        manifestProps.load(zis);
                    } else if (DB_FILE_NAME.equals(entry.getName())) {
                        Files.copy(zis, targetDb, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        dbExtracted = true;
                    }
                    zis.closeEntry();
                }
            }

            if (manifestProps == null || !dbExtracted) {
                throw new IllegalStateException("Invalid .hbk archive: missing manifest or company.hisabo");
            }

            String expectedSha = manifestProps.getProperty("sha256");
            String actualSha = computeSha256(targetDb);
            if (!actualSha.equalsIgnoreCase(expectedSha)) {
                Files.deleteIfExists(targetDb);
                throw new SecurityException("Backup integrity check failed: SHA-256 mismatch.");
            }

            FlywayMigrationRunner.migrate(targetDb);
            try (ConnectionManager cm = new ConnectionManager(targetDb);
                 Connection conn = cm.openConnection()) {
                return companyRepository.findProfile(conn)
                        .orElseThrow(() -> new IllegalStateException("Restored database has no company_profile"));
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to restore .hbk backup from " + hbkFile, e);
        }
    }

    private byte[] serializeManifest(BackupManifest manifest) throws IOException {
        Properties props = new Properties();
        props.setProperty("companyCode", manifest.companyCode());
        props.setProperty("companyName", manifest.companyName());
        props.setProperty("databaseFileName", manifest.databaseFileName());
        props.setProperty("sha256", manifest.sha256Checksum());
        props.setProperty("createdAt", manifest.createdAt().toString());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        props.store(out, "HisaboERP Portable Backup Manifest");
        return out.toByteArray();
    }

    private String computeSha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
