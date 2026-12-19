package dev.munshi.shop;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ShopAssistantTest {

    private static final List<String> BOOKS = List.of("{\"orders\":3,\"total\":\"₹1250\",\"cash\":\"₹1000\"}");

    @Test
    void amountsFromTheBooksMayBeWrittenInAnyStyle() {
        assertThat(ShopAssistant.checked("Aaj ₹1,250 ki bikri hui.", BOOKS)).isEqualTo("Aaj ₹1,250 ki bikri hui.");
        assertThat(ShopAssistant.checked("Aaj 1250 rupaye ki bikri hui.", BOOKS)).startsWith("Aaj 1250");
    }

    @Test
    void anAmountThatIsNotInTheBooksIsNeverShown() {
        assertThat(ShopAssistant.checked("Aaj ₹1350 ki bikri hui.", BOOKS)).doesNotContain("1350").contains("₹1250");
        assertThat(ShopAssistant.checked("Around Rs 5000", List.of())).doesNotContain("5000");
    }
}
