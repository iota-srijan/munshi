package dev.munshi.conversation;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Replies are saved in the same transaction as the change they talk about, and sent afterwards. So a customer never
 * hears "confirmed" about something that was rolled back, and a crash never swallows a reply.
 */
@Repository
public class Outbox {

    public record Unsent(long id, String address, String body) {
    }

    private final JdbcClient db;

    public Outbox(JdbcClient db) {
        this.db = db;
    }

    /** The web page reads this table itself, so for it a saved reply is a sent one. */
    public void send(long customerId, Long messageId, String body) {
        db.sql("""
                INSERT INTO reply (customer_id, message_id, body, sent_at)
                SELECT id, :message, :body, CASE WHEN channel = 'web' THEN now() END FROM customer WHERE id = :customer""")
                .param("message", messageId, java.sql.Types.BIGINT).param("body", body).param("customer", customerId).update();
    }

    public List<Unsent> unsent(String channel, int limit) {
        return db.sql("""
                SELECT r.id, c.address, r.body FROM reply r JOIN customer c ON c.id = r.customer_id
                WHERE r.sent_at IS NULL AND c.channel = ? ORDER BY r.id LIMIT ?""").params(channel, limit)
                .query((rs, n) -> new Unsent(rs.getLong(1), rs.getString(2), rs.getString(3))).list();
    }

    public void markSent(long replyId) {
        db.sql("UPDATE reply SET sent_at = now() WHERE id = ?").param(replyId).update();
    }
}
