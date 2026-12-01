package app.vercel.originsd.hisaboerp.features.company.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Metadata stored inside every portable .hbk backup archive for integrity verification.
 */
public record BackupManifest(
        String companyCode,
        String companyName,
        String databaseFileName,
        String sha256Checksum,
        Instant createdAt
) {
    public BackupManifest {
        Objects.requireNonNull(companyCode, "companyCode");
        Objects.requireNonNull(companyName, "companyName");
        Objects.requireNonNull(databaseFileName, "databaseFileName");
        Objects.requireNonNull(sha256Checksum, "sha256Checksum");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
