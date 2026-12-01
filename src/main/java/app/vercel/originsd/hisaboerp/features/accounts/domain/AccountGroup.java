package app.vercel.originsd.hisaboerp.features.accounts.domain;

import java.util.Objects;

/**
 * Pure domain entity for an Account Group (15 Primary Groups + 13 Sub-Groups + custom groups).
 */
public record AccountGroup(
        long id,
        String name,
        Long parentId,
        AccountNature nature,
        boolean primary,
        boolean affectsGrossProfit,
        int sortOrder
) {
    public AccountGroup {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Account Group name must not be blank");
        }
        Objects.requireNonNull(nature, "nature must not be null");
    }
}
