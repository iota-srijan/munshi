package dev.munshi.order;

import dev.munshi.order.Order.Status;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public class OrderRepository {

    private static final String SELECT = """
            SELECT o.*, c.name AS customer FROM shop_order o JOIN customer c ON c.id = o.customer_id
            """;

    private final JdbcClient db;

    public OrderRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Order> openOrder(long customerId) {
        return db.sql(SELECT + "WHERE o.customer_id = ? AND o.status = 'OPEN'").param(customerId).query(this::order).optional()
                .map(this::withLines);
    }

    public Optional<Order> lastConfirmed(long customerId) {
        return db.sql(SELECT + "WHERE o.customer_id = ? AND o.status = 'CONFIRMED' ORDER BY o.decided_at DESC LIMIT 1")
                .param(customerId).query(this::order).optional().map(this::withLines);
    }

    public Optional<Order> find(long id) {
        return db.sql(SELECT + "WHERE o.id = ?").param(id).query(this::order).optional().map(this::withLines);
    }

    public List<Order> latest(Status status, int limit) {
        return db.sql(SELECT + "WHERE o.status = ? ORDER BY o.id DESC LIMIT ?").params(status.name(), limit).query(this::order).list()
                .stream().map(this::withLines).toList();
    }

    /**
     * Waits for anyone else who is changing this order and says what state they left it in.
     * Must be called inside a transaction.
     */
    public Status lock(long orderId) {
        return Status.valueOf(db.sql("SELECT status FROM shop_order WHERE id = ? FOR UPDATE").param(orderId)
                .query(String.class).single());
    }

    public long create(long customerId) {
        return db.sql("INSERT INTO shop_order (customer_id, status) VALUES (?, 'OPEN') RETURNING id").param(customerId)
                .query(Long.class).single();
    }

    public void insertLine(long orderId, NewLine line, long pricePaise) {
        db.sql("""
                INSERT INTO order_line (order_id, said, said_amount, state, product_id, quantity, price_paise, options, warning)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(orderId, line.said(), line.saidAmount(), line.state().name(), line.productId(), line.quantity(),
                        pricePaise, line.options().toArray(Long[]::new), line.warning())
                .update();
    }

    public void updateLine(long lineId, OrderLine.State state, Long productId, Integer quantity, long pricePaise, String warning) {
        db.sql("""
                UPDATE order_line SET state = ?, product_id = ?, quantity = ?, price_paise = ?, warning = ?, options = '{}'
                WHERE id = ?""")
                .params(state.name(), productId, quantity, pricePaise, warning, lineId).update();
    }

    public void deleteLine(long lineId) {
        db.sql("DELETE FROM order_line WHERE id = ?").param(lineId).update();
    }

    /** Adds up the order again and marks it as changed. */
    public void touch(long orderId) {
        db.sql("""
                UPDATE shop_order SET version = version + 1,
                    total_paise = (SELECT coalesce(sum(price_paise), 0) FROM order_line WHERE order_id = :id AND state = 'OK')
                WHERE id = :id""").param("id", orderId).update();
    }

    public void decide(long orderId, Status status, String payBy) {
        db.sql("UPDATE shop_order SET status = ?, pay_by = ?, decided_at = now() WHERE id = ?")
                .params(status.name(), payBy, orderId).update();
    }

    public void saveCorrection(long orderId, OrderLine before, Long toProduct, Integer toQuantity) {
        db.sql("""
                INSERT INTO correction (order_id, said, said_amount, from_product_id, to_product_id, from_quantity, to_quantity)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(orderId, before.said(), before.saidAmount(), before.productId(), toProduct, before.quantity(), toQuantity)
                .update();
    }

    /** What the customer bought in the last three months. Decides which milk "doodh" is. */
    public Set<Long> boughtBefore(long customerId) {
        return new HashSet<>(db.sql("""
                SELECT DISTINCT l.product_id FROM order_line l JOIN shop_order o ON o.id = l.order_id
                WHERE o.customer_id = ? AND o.status = 'CONFIRMED' AND l.state = 'OK' AND o.decided_at > now() - interval '90 days'""")
                .param(customerId).query(Long.class).list());
    }

    private Order withLines(Order o) {
        List<OrderLine> lines = db.sql("SELECT * FROM order_line WHERE order_id = ? ORDER BY id").param(o.id()).query(this::line).list();
        return new Order(o.id(), o.customerId(), o.customer(), o.status(), o.totalPaise(), o.version(), o.payBy(), o.createdAt(), lines);
    }

    private Order order(ResultSet rs, int n) throws SQLException {
        return new Order(rs.getLong("id"), rs.getLong("customer_id"), rs.getString("customer"), Status.valueOf(rs.getString("status")),
                rs.getLong("total_paise"), rs.getInt("version"), rs.getString("pay_by"),
                rs.getObject("created_at", OffsetDateTime.class), List.of());
    }

    private OrderLine line(ResultSet rs, int n) throws SQLException {
        Array options = rs.getArray("options");
        return new OrderLine(rs.getLong("id"), rs.getString("said"), rs.getString("said_amount"),
                OrderLine.State.valueOf(rs.getString("state")), rs.getObject("product_id", Long.class),
                rs.getObject("quantity", Integer.class), rs.getLong("price_paise"),
                Arrays.asList((Long[]) options.getArray()), rs.getString("warning"));
    }
}
