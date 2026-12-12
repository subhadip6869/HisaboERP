package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface CostCentreRepository {

    List<CostCentre> findAllActive();

    Optional<CostCentre> findById(long id);

    CostCentre insert(Connection conn, CostCentre costCentre);

    CostCentre update(Connection conn, CostCentre costCentre);

    void softDelete(Connection conn, long id);

    int countUsages(long costCentreId);

    void replaceVoucherAllocations(Connection conn, long voucherId, List<CostCentreAllocation> allocations);

    List<CostCentreAllocation> findAllocationsByVoucher(long voucherId);
}
