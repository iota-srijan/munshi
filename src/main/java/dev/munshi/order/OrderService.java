package dev.munshi.order;

import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.Sound;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.conversation.Outbox;
import dev.munshi.conversation.Replies;
import dev.munshi.khata.Khata;
import dev.munshi.order.Order.Status;
import dev.munshi.order.OrderLine.State;
import dev.munshi.reading.ReadMessage.Action;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Every change to an order goes through here, whether it comes from the customer or from the shopkeeper. */
@Service
@Transactional
public class OrderService {

    /** The order is not in the state the caller thinks it is. The web layer answers 409. */
    public static class Conflict extends RuntimeException {
        public Conflict(String message) {
            super(message);
        }
    }

    private final OrderRepository orders;
    private final Catalogue catalogue;
    private final WordSearch words;
    private final Khata khata;
    private final Outbox outbox;
    private final Replies replies;

    public OrderService(OrderRepository orders, Catalogue catalogue, WordSearch words, Khata khata, Outbox outbox, Replies replies) {
        this.orders = orders;
        this.catalogue = catalogue;
        this.words = words;
        this.khata = khata;
        this.outbox = outbox;
        this.replies = replies;
    }

    // ---- what the customer does ----

    /** Adds, changes or removes lines of the customer's open order and starts one if needed. */
    public Order apply(long customerId, List<NewLine> lines) {
        Optional<Order> existing = orders.openOrder(customerId);
        // The shopkeeper may confirm the order while we wait for the lock. Then this message starts the next order.
        long id = existing.map(Order::id).filter(o -> orders.lock(o) == Status.OPEN).orElseGet(() -> orders.create(customerId));
        for (NewLine line : lines) {
            Optional<OrderLine> same = orders.find(id).orElseThrow().lines().stream().filter(l -> isSame(l, line)).findFirst();
            switch (line.action()) {
                case REMOVE -> same.ifPresent(l -> orders.deleteLine(l.id()));
                case CHANGE -> same.ifPresentOrElse(l -> replace(id, l, line), () -> add(id, line));
                case ADD -> same.filter(l -> l.state() == State.OK && line.state() == State.OK)
                        .ifPresentOrElse(l -> addMore(l, line), () -> add(id, line));
            }
        }
        orders.touch(id);
        return orders.find(id).orElseThrow();
    }

    public Order repeatLast(long customerId, Order last) {
        List<NewLine> lines = last.lines().stream().filter(l -> l.state() == State.OK)
                .map(l -> new NewLine(Action.ADD, l.said(), l.saidAmount(),
                        catalogue.get(l.productId()).inStock() ? State.OK : State.NOT_SOLD, l.productId(),
                        catalogue.get(l.productId()).inStock() ? l.quantity() : null, List.of(), null))
                .toList();
        return apply(customerId, lines);
    }

    /** Fills in a line the customer was asked about. A null product removes the line: "rehne do". */
    public Order answer(long orderId, long lineId, Long productId, LineMaker.Result quantity) {
        lockOpen(orderId);
        if (productId == null) {
            orders.deleteLine(lineId);
        } else {
            boolean known = quantity.units() != null;
            orders.updateLine(lineId, known ? State.OK : State.HOW_MUCH, productId, quantity.units(),
                    known ? catalogue.get(productId).priceOf(quantity.units()) : 0, quantity.note());
        }
        orders.touch(orderId);
        return orders.find(orderId).orElseThrow();
    }

    public void cancel(long orderId) {
        lockOpen(orderId);
        orders.decide(orderId, Status.CANCELLED, null);
    }

    // ---- what the shopkeeper does ----

    /**
     * The only way an order becomes real. {@code version} is the one the shopkeeper saw: if the customer added something
     * in the meantime, nothing is confirmed and the shopkeeper looks again.
     */
    public Order confirm(long orderId, int version, String payBy) {
        Order order = openAt(orderId, version);
        if (!order.readyToConfirm()) {
            throw new Conflict("There are still open questions in this order");
        }
        orders.decide(orderId, Status.CONFIRMED, payBy);
        if (payBy.equals("KHATA")) {
            khata.addOrder(order.customerId(), orderId, order.totalPaise());
        }
        outbox.send(order.customerId(), null, replies.confirmed(order, payBy));
        return orders.find(orderId).orElseThrow();
    }

    public void reject(long orderId, int version) {
        Order order = openAt(orderId, version);
        orders.decide(orderId, Status.REJECTED, null);
        outbox.send(order.customerId(), null, replies.rejected());
    }

    /** The shopkeeper corrects a line. The correction is kept, and an unknown phrase is learned. */
    public Order correct(long orderId, int version, long lineId, long productId, int quantity) {
        Order order = openAt(orderId, version);
        OrderLine before = line(order, lineId);
        Product product = catalogue.get(productId);
        if (quantity <= 0 || !product.loose() && quantity % product.packSize() != 0) {
            throw new IllegalArgumentException("That quantity cannot be sold");
        }
        orders.saveCorrection(orderId, before, productId, quantity);
        orders.updateLine(lineId, State.OK, productId, quantity, product.priceOf(quantity), null);
        boolean otherProduct = before.productId() == null || before.productId() != productId;
        // "doodh" is known and means three milks; one customer's choice must not change that for everybody.
        if (otherProduct && words.certain(before.said()).isEmpty()) {
            catalogue.learnWord(String.join(" ", Sound.words(before.said())), productId);
        }
        orders.touch(orderId);
        return orders.find(orderId).orElseThrow();
    }

    public Order removeLine(long orderId, int version, long lineId) {
        Order order = openAt(orderId, version);
        orders.saveCorrection(orderId, line(order, lineId), null, null);
        orders.deleteLine(lineId);
        orders.touch(orderId);
        return orders.find(orderId).orElseThrow();
    }

    // ---- helpers ----

    private void lockOpen(long orderId) {
        Status status = orders.lock(orderId);
        if (status != Status.OPEN) {
            throw new Conflict("This order is already " + status);
        }
    }

    private Order openAt(long orderId, int version) {
        if (orders.find(orderId).isEmpty()) {
            throw new IllegalArgumentException("No order " + orderId);
        }
        lockOpen(orderId);
        Order order = orders.find(orderId).orElseThrow();
        if (order.version() != version) {
            throw new Conflict("The customer changed this order just now, please look again");
        }
        return order;
    }

    private static OrderLine line(Order order, long lineId) {
        return order.lines().stream().filter(l -> l.id() == lineId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No line " + lineId));
    }

    private static boolean isSame(OrderLine old, NewLine line) {
        if (old.productId() != null && line.productId() != null) {
            return old.productId().equals(line.productId());
        }
        return Sound.keys(old.said()).equals(Sound.keys(line.said()));
    }

    private void add(long orderId, NewLine line) {
        orders.insertLine(orderId, line, line.state() == State.OK ? catalogue.get(line.productId()).priceOf(line.quantity()) : 0);
    }

    private void addMore(OrderLine old, NewLine line) {
        int quantity = old.quantity() + line.quantity();
        orders.updateLine(old.id(), State.OK, old.productId(), quantity, catalogue.get(old.productId()).priceOf(quantity),
                line.warning() == null ? old.warning() : line.warning());
    }

    private void replace(long orderId, OrderLine old, NewLine line) {
        if (line.state() == State.WHICH && old.productId() != null) {
            return;     // the product was clear before, and the new amount could not be tied to it: keep what we had
        }
        orders.deleteLine(old.id());
        add(orderId, line);
    }
}
