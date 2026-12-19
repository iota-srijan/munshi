package dev.munshi.order;

import dev.munshi.reading.ReadMessage.Action;

import java.util.List;

/** A line that has been worked out but not saved yet. */
public record NewLine(Action action, String said, String saidAmount, OrderLine.State state, Long productId, Integer quantity,
                      List<Long> options, String warning) {
}
