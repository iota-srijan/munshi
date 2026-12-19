package dev.munshi.khata;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

/** The credit book. Entries are only ever added, a mistake is corrected by a new entry, exactly as on paper. */
@Repository
public class Khata {

    public record Entry(long id, long amountPaise, String note, OffsetDateTime createdAt) {
    }

    public record Balance(long customerId, String customer, long paise) {
    }

    private final JdbcClient db;

    public Khata(JdbcClient db) {
        this.db = db;
    }

    /** The unique order id in the table makes it impossible to write one order into the khata twice. */
    public void addOrder(long customerId, long orderId, long paise) {
        db.sql("INSERT INTO khata_entry (customer_id, order_id, amount_paise, note) VALUES (?, ?, ?, ?)")
                .params(customerId, orderId, paise, "Order " + orderId).update();
    }

    public void addPayment(long customerId, long paise) {
        if (paise <= 0) {
            throw new IllegalArgumentException("A payment must be more than zero");
        }
        db.sql("INSERT INTO khata_entry (customer_id, amount_paise, note) VALUES (?, ?, 'Payment')").params(customerId, -paise).update();
    }

    public long balance(long customerId) {
        return db.sql("SELECT coalesce(sum(amount_paise), 0) FROM khata_entry WHERE customer_id = ?").param(customerId)
                .query(Long.class).single();
    }

    public List<Balance> balances() {
        return db.sql("""
                SELECT c.id AS customer_id, c.name AS customer, coalesce(sum(k.amount_paise), 0) AS paise
                FROM customer c LEFT JOIN khata_entry k ON k.customer_id = c.id
                GROUP BY c.id ORDER BY paise DESC, c.name""")
                .query((rs, n) -> new Balance(rs.getLong(1), rs.getString(2), rs.getLong(3))).list();
    }

    public List<Entry> entries(long customerId) {
        return db.sql("SELECT * FROM khata_entry WHERE customer_id = ? ORDER BY id DESC LIMIT 50").param(customerId)
                .query((rs, n) -> new Entry(rs.getLong("id"), rs.getLong("amount_paise"), rs.getString("note"),
                        rs.getObject("created_at", OffsetDateTime.class))).list();
    }
}
