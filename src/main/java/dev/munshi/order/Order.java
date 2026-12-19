package dev.munshi.order;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** @param version goes up with every change, so nobody confirms an order that changed while they were looking at it */
public record Order(long id, long customerId, String customer, Status status, long totalPaise, int version, String payBy,
                    OffsetDateTime createdAt, List<OrderLine> lines) {

    public enum Status { OPEN, CONFIRMED, REJECTED, CANCELLED }

    public Optional<OrderLine> firstQuestion() {
        return lines.stream().filter(OrderLine::open).findFirst();
    }

    public boolean readyToConfirm() {
        return firstQuestion().isEmpty() && lines.stream().anyMatch(l -> l.state() == OrderLine.State.OK);
    }
}
