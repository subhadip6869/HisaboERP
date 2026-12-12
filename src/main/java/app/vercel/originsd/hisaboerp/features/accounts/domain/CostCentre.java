package app.vercel.originsd.hisaboerp.features.accounts.domain;

/**
 * Pure domain entity for hierarchical Cost Centres (Departments, Branches, Projects).
 */
public record CostCentre(
        long id,
        String name,
        Long parentId,
        String category,
        boolean active
) {
    public CostCentre {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Cost Centre name must not be blank");
        }
        name = name.trim();
        if (category == null || category.isBlank()) {
            category = "Primary Cost Category";
        }
    }
}
