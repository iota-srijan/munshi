package dev.munshi.conversation;

import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.Unit;

import java.math.BigDecimal;

/** Writes money and quantities the way a shop does. */
public final class Say {

    private Say() {
    }

    public static String rupees(long paise) {
        BigDecimal r = BigDecimal.valueOf(Math.abs(paise), 2);
        return (paise < 0 ? "-" : "") + "₹" + (paise % 100 == 0 ? r.setScale(0).toPlainString() : r.toPlainString());
    }

    public static String amount(Product product, int quantity) {
        if (!product.loose()) {
            return quantity / product.packSize() + " x";
        }
        if (product.unit() == Unit.PIECE) {
            return quantity + " x";
        }
        String small = product.unit() == Unit.GRAM ? " g" : " ml";
        String large = product.unit() == Unit.GRAM ? " kg" : " L";
        return quantity >= 1000 ? BigDecimal.valueOf(quantity, 3).stripTrailingZeros().toPlainString() + large : quantity + small;
    }

    /** "₹45 / kg" or "₹29" */
    public static String price(Product product) {
        String price = rupees(product.pricePaise());
        if (!product.loose()) {
            return price;
        }
        return price + (product.unit() == Unit.PIECE ? " / " + (product.packSize() == 1 ? "piece" : product.packSize()) : " / kg");
    }
}
