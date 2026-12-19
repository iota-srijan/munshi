package dev.munshi.catalogue;

import java.util.List;

/**
 * Something the shop sells.
 *
 * @param loose      true = any quantity can be sold, false = whole packets only
 * @param packSize   how many base units {@code pricePaise} pays for
 * @param words      what customers call it, several products can share a word
 */
public record Product(long id, String sku, String name, String category, Unit unit, boolean loose,
                      int packSize, long pricePaise, boolean inStock, List<String> words) {

    /** Shops round loose goods to a whole rupee, so this does too. */
    public long priceOf(int quantity) {
        if (!loose) {
            return pricePaise * (quantity / packSize);
        }
        long rupees = Math.round(pricePaise * (double) quantity / packSize / 100);
        return Math.max(1, rupees) * 100;
    }
}
