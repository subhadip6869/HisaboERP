package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Maps VoucherParentType to its VoucherPostingStrategy (OCP).
 */
public final class VoucherPostingStrategyRegistry {

    private final Map<VoucherParentType, VoucherPostingStrategy> strategies = new EnumMap<>(VoucherParentType.class);

    public VoucherPostingStrategyRegistry(List<VoucherPostingStrategy> strategyList) {
        for (VoucherPostingStrategy strategy : strategyList) {
            strategies.put(strategy.supportedType(), strategy);
        }
    }

    public VoucherPostingStrategy getStrategy(VoucherParentType type) {
        VoucherPostingStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new IllegalArgumentException("No VoucherPostingStrategy registered for " + type);
        }
        return strategy;
    }
}
