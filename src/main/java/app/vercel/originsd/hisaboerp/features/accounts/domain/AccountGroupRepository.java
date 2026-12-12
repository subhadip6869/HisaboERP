package app.vercel.originsd.hisaboerp.features.accounts.domain;

import java.util.List;
import java.util.Optional;

/**
 * Repository contract for Account Groups.
 */
public interface AccountGroupRepository {

    List<AccountGroup> findAll();

    Optional<AccountGroup> findById(long id);

    Optional<AccountGroup> findByName(String name);

    AccountGroup create(String name, Long parentId, AccountNature nature, boolean affectsGrossProfit);

    void update(long groupId, String name, Long parentId, AccountNature nature, boolean affectsGrossProfit);

    void delete(long groupId);

    int countChildGroups(long groupId);

    int countActiveLedgers(long groupId);
}
