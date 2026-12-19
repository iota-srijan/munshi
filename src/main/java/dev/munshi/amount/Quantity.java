package dev.munshi.amount;

import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.Unit;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The result of applying "2 kilo" to a real product: a whole number of base units, or a reason to ask. */
public sealed interface Quantity {

    /** @param warning something the shopkeeper should look at, or null */
    record Known(int units, String warning) implements Quantity {
    }

    /** @param why a short reason the customer can understand */
    record Ask(String why) implements Quantity {
    }

    /** Above this a line is probably a mistake, such as 20 kilo for 2 kilo. */
    long LARGE_PAISE = 2_000_00;

    static Quantity of(Amount amount, Product product) {
        BigDecimal n = amount.number();
        BigDecimal pack = BigDecimal.valueOf(product.packSize());
        String warning = null;
        BigDecimal units = switch (amount.measure()) {
            case KILO, LITRE -> n.movePointRight(3);
            case GRAM, ML -> n;
            case DOZEN -> n.multiply(BigDecimal.valueOf(12));
            case PIECE -> n;
            case PACKET -> n.multiply(pack);
            case RUPEES -> n.movePointRight(2).multiply(pack)
                    .divide(BigDecimal.valueOf(product.pricePaise()), 0, RoundingMode.HALF_UP);
            case NONE -> withoutMeasure(n, product);
        };

        boolean weighed = switch (amount.measure()) {
            case KILO, LITRE, GRAM, ML -> true;
            default -> false;
        };
        if (weighed && product.unit() == Unit.PIECE) {
            return new Ask("piece mein milta hai");
        }
        if (amount.measure() == Amount.Measure.PIECE && product.unit() != Unit.PIECE) {
            if (product.loose()) {
                return new Ask("kilo mein milta hai");
            }
            units = n.multiply(pack);                              // "2 piece maggi" = 2 packets
        }
        if (amount.measure() == Amount.Measure.DOZEN && product.unit() != Unit.PIECE) {
            if (product.loose()) {
                return new Ask("kilo mein milta hai");
            }
            units = n.multiply(BigDecimal.valueOf(12)).multiply(pack);
        }
        if (amount.measure() == Amount.Measure.PACKET && product.loose()) {
            return new Ask("khula milta hai, packet nahi");
        }
        boolean litres = amount.measure() == Amount.Measure.LITRE || amount.measure() == Amount.Measure.ML;
        if (weighed && litres != (product.unit() == Unit.ML)) {
            warning = "said in " + (litres ? "litres" : "kilos") + ", sold in " + (litres ? "grams" : "ml");
        }

        BigDecimal whole = units.setScale(0, RoundingMode.HALF_UP);
        if (whole.signum() <= 0 || whole.compareTo(BigDecimal.valueOf(1_000_000)) > 0) {
            return new Ask("matra samajh nahi aayi");
        }
        int result = whole.intValueExact();
        if (!product.loose() && result % product.packSize() != 0) {
            return new Ask("sirf poore packet mein milta hai");
        }
        if (product.priceOf(result) > LARGE_PAISE) {
            warning = "large quantity, please check";
        }
        return new Known(result, warning);
    }

    /** A bare number. "2 maggi" is two packets and "6 ande" is six eggs, but "2 aloo" could be anything. */
    private static BigDecimal withoutMeasure(BigDecimal n, Product product) {
        if (!product.loose()) {
            BigDecimal pack = BigDecimal.valueOf(product.packSize());
            boolean countsPieces = product.unit() == Unit.PIECE && n.remainder(pack).signum() == 0;
            return countsPieces ? n : n.multiply(pack);
        }
        if (product.unit() == Unit.PIECE) {
            return n;
        }
        // Loose goods: "aadha" or "2" means kilos, "250" means grams.
        return n.compareTo(BigDecimal.valueOf(50)) >= 0 ? n : n.movePointRight(3);
    }
}
