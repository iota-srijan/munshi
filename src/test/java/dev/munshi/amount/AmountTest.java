package dev.munshi.amount;

import dev.munshi.amount.Amount.Measure;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.Unit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AmountTest {

    private static final Product SUGAR = new Product(1, "SUGAR", "Sugar", "staple", Unit.GRAM, true, 1000, 45_00, true, List.of());
    private static final Product MILK = new Product(2, "MILK", "Milk 500 ml", "dairy", Unit.ML, false, 500, 29_00, true, List.of());
    private static final Product EGG = new Product(3, "EGG", "Egg", "dairy", Unit.PIECE, true, 1, 8_00, true, List.of());
    private static final Product CANDLES = new Product(4, "CANDLE", "Candles, pack of 6", "home", Unit.PIECE, false, 6, 40_00, true, List.of());
    private static final Product ATTA_BAG = new Product(5, "ATTA", "Atta 5 kg", "grain", Unit.GRAM, false, 5000, 285_00, true, List.of());

    @ParameterizedTest
    @CsvSource({
            "2 kilo, 2, KILO", "aadha kilo, 0.5, KILO", "dedh kilo, 1.5, KILO", "sava kilo, 1.25, KILO", "saadhe teen kilo, 3.5, KILO",
            "dhai sau gram, 250, GRAM", "do sau pachaas gram, 250, GRAM", "250g, 250, GRAM", "1/2 kg, 0.5, KILO", "2 1/2 kilo, 2.5, KILO",
            "pav bhar, 0.25, KILO", "teen pav, 0.75, KILO", "ek darjan, 1, DOZEN", "do packet, 2, PACKET", "kilo bhar, 1, KILO",
            "20 rupaye ka, 20, RUPEES", "₹20 ka, 20, RUPEES", "rs.20, 20, RUPEES", "das rupaye, 10, RUPEES",
            "दो किलो, 2, KILO", "२ पैकेट, 2, PACKET", "ढाई सौ ग्राम, 250, GRAM", "साढ़े तीन किलो, 3.5, KILO", "आधा किलो, 0.5, KILO",
            "2, 2, NONE", "ek, 1, NONE", "2 kilo bhej do, 2, KILO", "ek kar do, 1, NONE", "1.5 litre, 1.5, LITRE"})
    void readsAmounts(String text, BigDecimal number, Measure measure) {
        assertThat(AmountParser.parse(text)).contains(new Amount(number, measure));
    }

    /** "ek do kilo" means one or two. Asking is better than picking one. */
    @ParameterizedTest
    @ValueSource(strings = {"", "thoda sa", "bhej do", "rehne do", "ek do kilo", "0 kilo", "rupaye ka", "jaldi"})
    void admitsThatThereIsNoAmount(String text) {
        assertThat(AmountParser.parse(text)).isEmpty();
    }

    @Test
    void looseGoodsTakeAnyWeight() {
        assertThat(apply("250 gram", SUGAR)).isEqualTo(new Quantity.Known(250, null));
        assertThat(apply("2", SUGAR)).isEqualTo(new Quantity.Known(2000, null));
        assertThat(apply("20 rupaye", SUGAR)).isEqualTo(new Quantity.Known(444, null));
        assertThat(SUGAR.priceOf(444)).isEqualTo(20_00);
    }

    @Test
    void packetsAreSoldWhole() {
        assertThat(apply("2 packet", MILK)).isEqualTo(new Quantity.Known(1000, null));
        assertThat(apply("1 litre", MILK)).isEqualTo(new Quantity.Known(1000, null));
        assertThat(apply("2", MILK)).isEqualTo(new Quantity.Known(1000, null));
        assertThat(apply("750 ml", MILK)).isInstanceOf(Quantity.Ask.class);
        assertThat(apply("1 kilo", ATTA_BAG)).isInstanceOf(Quantity.Ask.class);
        assertThat(MILK.priceOf(1000)).isEqualTo(58_00);
    }

    @Test
    void piecesAreCounted() {
        assertThat(apply("1 dozen", EGG)).isEqualTo(new Quantity.Known(12, null));
        assertThat(apply("6", CANDLES)).isEqualTo(new Quantity.Known(6, null));
        assertThat(apply("1", CANDLES)).isEqualTo(new Quantity.Known(6, null));
        assertThat(apply("1 kilo", EGG)).isInstanceOf(Quantity.Ask.class);
    }

    @Test
    void aHugeAmountIsFlaggedAndAnAbsurdOneIsRefused() {
        assertThat(apply("200 kilo", SUGAR)).isEqualTo(new Quantity.Known(200_000, "large quantity, please check"));
        assertThat(apply("9999999 kilo", SUGAR)).isInstanceOf(Quantity.Ask.class);
    }

    private static Quantity apply(String text, Product product) {
        return Quantity.of(AmountParser.parse(text).orElseThrow(), product);
    }
}
