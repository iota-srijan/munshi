package dev.munshi.conversation;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Every incoming message, saved before anything else happens to it. */
@Repository
public class Inbox {

    public record Waiting(long id, long customerId, String customer, String body, String reason, OffsetDateTime receivedAt) {
    }

    private final JdbcClient db;

    public Inbox(JdbcClient db) {
        this.db = db;
    }

    /** @return false if this message was delivered before. Chat services repeat a message when they miss our answer. */
    @Transactional
    public boolean save(String channel, String address, String name, String externalId, String body) {
        long customer = db.sql("""
                INSERT INTO customer (channel, address, name) VALUES (?, ?, ?)
                ON CONFLICT (channel, address) DO UPDATE SET name = excluded.name RETURNING id""")
                .params(channel, address, name).query(Long.class).single();
        return db.sql("""
                INSERT INTO message (customer_id, external_id, body) VALUES (?, ?, ?)
                ON CONFLICT (customer_id, external_id) DO NOTHING""").params(customer, externalId, body).update() == 1;
    }

    public Optional<Message> next() {
        return db.sql("SELECT id, customer_id, body, attempts FROM message WHERE status = 'NEW' ORDER BY id LIMIT 1")
                .query((rs, n) -> new Message(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4))).optional();
    }

    public void done(long messageId) {
        db.sql("UPDATE message SET status = 'DONE' WHERE id = ?").param(messageId).update();
    }

    public void needsPerson(long messageId, String reason) {
        db.sql("UPDATE message SET status = 'NEEDS_PERSON', reason = ? WHERE id = ?").params(reason, messageId).update();
    }

    public void failed(long messageId) {
        db.sql("UPDATE message SET attempts = attempts + 1 WHERE id = ?").param(messageId).update();
    }

    public List<Waiting> waitingForPerson() {
        return db.sql("""
                SELECT m.id, m.customer_id, c.name, m.body, m.reason, m.received_at FROM message m
                JOIN customer c ON c.id = m.customer_id WHERE m.status = 'NEEDS_PERSON' ORDER BY m.id""")
                .query((rs, n) -> new Waiting(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getObject(6, OffsetDateTime.class))).list();
    }

    /** @return the customer to answer, or empty if someone else handled it already */
    public Optional<Long> handled(long messageId) {
        return db.sql("UPDATE message SET status = 'HANDLED' WHERE id = ? AND status = 'NEEDS_PERSON' RETURNING customer_id")
                .param(messageId).query(Long.class).optional();
    }
}
