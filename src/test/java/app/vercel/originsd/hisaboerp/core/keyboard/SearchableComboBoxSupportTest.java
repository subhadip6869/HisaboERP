package app.vercel.originsd.hisaboerp.core.keyboard;

import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountNature;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class SearchableComboBoxSupportTest {

    @Test
    void filterItemsSupportsMultiTokenCaseInsensitiveSearch() {
        List<String> groups = List.of(
                "Sundry Debtors [Asset]",
                "Sundry Creditors [Liability]",
                "Bank Accounts [Asset]",
                "Indirect Expenses [Expense]",
                "Duties & Taxes [Liability]"
        );

        assertThat(SearchableComboBoxSupport.filterItems(groups, Function.identity(), ""))
                .hasSize(5);
        assertThat(SearchableComboBoxSupport.filterItems(groups, Function.identity(), "sund deb"))
                .containsExactly("Sundry Debtors [Asset]");
        assertThat(SearchableComboBoxSupport.filterItems(groups, Function.identity(), "liab"))
                .containsExactly("Sundry Creditors [Liability]", "Duties & Taxes [Liability]");
        assertThat(SearchableComboBoxSupport.filterItems(groups, Function.identity(), "nonexistent"))
                .isEmpty();
    }

    @Test
    void accountNatureSeparatesDisplayNameFromDatabaseEnumName() {
        assertThat(AccountNature.LIABILITY.name()).isEqualTo("LIABILITY");
        assertThat(AccountNature.LIABILITY.getDisplayName()).isEqualTo("Liability");
        assertThat(AccountNature.ASSET.name()).isEqualTo("ASSET");
        assertThat(AccountNature.ASSET.getDisplayName()).isEqualTo("Asset");
    }
}
