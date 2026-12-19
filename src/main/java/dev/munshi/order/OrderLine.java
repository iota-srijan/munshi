package dev.munshi.order;

import java.util.List;

/** One thing the customer asked for, with how sure we are about it. */
public record OrderLine(long id, String said, String saidAmount, State state, Long productId, Integer quantity,
                        long pricePaise, List<Long> options, String warning) {

    public enum State {
        /** Product and quantity are known. */
        OK,
        /** Several products fit, see {@code options}. */
        WHICH,
        /** The product is known, the quantity is not. */
        HOW_MUCH,
        /** The shop does not have it. It stays visible so that the shopkeeper can disagree. */
        NOT_SOLD
    }

    public boolean open() {
        return state == State.WHICH || state == State.HOW_MUCH;
    }
}
