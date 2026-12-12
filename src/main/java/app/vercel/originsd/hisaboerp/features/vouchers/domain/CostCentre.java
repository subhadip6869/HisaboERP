package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Cost Centre master for departmental/project expense & revenue allocation in vouchers.
 */
public record CostCentre(
        long id,
        String name,
        String category,
        boolean active
) {
}
