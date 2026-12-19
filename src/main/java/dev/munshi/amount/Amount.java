package dev.munshi.amount;

import java.math.BigDecimal;

/** What the customer said about how much, before it is applied to a product. */
public record Amount(BigDecimal number, Measure measure) {

    public enum Measure { GRAM, KILO, ML, LITRE, PIECE, DOZEN, PACKET, RUPEES, NONE }
}
