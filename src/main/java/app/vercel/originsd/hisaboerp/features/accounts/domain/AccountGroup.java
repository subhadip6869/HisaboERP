package app.vercel.originsd.hisaboerp.features.accounts.domain;

import java.util.Objects;

/**
 * Pure domain entity for an Account Group (15 Primary Groups + 13 Sub-Groups + custom sub-groups).
 */
public record AccountGroup(
        long id,
        String name,
        Long parentId,
        AccountNature nature,
        boolean primary,
        boolean affectsGrossProfit,
        int sortOrder,
        boolean systemDefault
) {
    public AccountGroup(
            long id,
            String name,
            Long parentId,
            AccountNature nature,
            boolean primary,
            boolean affectsGrossProfit,
            int sortOrder
    ) {
        this(id, name, parentId, nature, primary, affectsGrossProfit, sortOrder,
                primary || (sortOrder >= 1 && sortOrder <= 28));
    }

    public AccountGroup {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Account Group name must not be blank");
        }
        Objects.requireNonNull(nature, "nature must not be null");
    }
}
