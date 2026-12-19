package dev.munshi.reading;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * Everything the model is allowed to say about a message. There is deliberately no product, price or total in here:
 * the model copies words, and ordinary code decides what they mean.
 */
@JsonPropertyOrder({"intent", "items"})
public record ReadMessage(Intent intent, List<Line> items) {

    public enum Intent {
        /** Wants to add, change or remove goods. */
        ORDER,
        /** Wants the same as last time. */
        REPEAT,
        /** Asks what something costs or whether it is there. */
        PRICE,
        /** Asks how much they owe. */
        BALANCE,
        /** Wants to cancel the whole order. */
        CANCEL,
        /** Hello, thanks, ok. */
        GREETING,
        /** Anything else. A person answers. */
        OTHER
    }

    public enum Action { ADD, REMOVE, CHANGE }

    /**
     * @param item   the customer's own words for the product
     * @param amount the customer's own words for how much, empty if not said
     */
    @JsonPropertyOrder({"item", "amount", "action"})
    public record Line(String item, String amount, Action action) {
    }

    public ReadMessage {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
