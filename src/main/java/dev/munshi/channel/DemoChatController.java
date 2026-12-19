package dev.munshi.channel;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A pretend WhatsApp for trying things out. Anybody could write as any customer here, so it only exists in the
 * {@code demo} profile and must never be switched on for a real shop.
 */
@RestController
@Profile("demo")
@RequestMapping("/api/demo-chat/{name}")
public class DemoChatController {

    public record Sent(String text, String id) {
    }

    public record Bubble(boolean mine, String text) {
    }

    private final Incoming incoming;
    private final JdbcClient db;

    public DemoChatController(Incoming incoming, JdbcClient db) {
        this.incoming = incoming;
        this.db = db;
    }

    @PostMapping
    public Map<String, Boolean> send(@PathVariable String name, @RequestBody Sent message) {
        String id = message.id() == null ? UUID.randomUUID().toString() : message.id();
        return Map.of("fresh", incoming.accept("web", name, name, id, message.text()));
    }

    @GetMapping
    public Map<String, Object> read(@PathVariable String name) {
        List<Bubble> bubbles = db.sql("""
                SELECT mine, body FROM (
                    SELECT true AS mine, m.body, m.received_at AS at FROM message m JOIN customer c ON c.id = m.customer_id
                    WHERE c.channel = 'web' AND c.address = :name
                    UNION ALL
                    SELECT false, r.body, r.created_at FROM reply r JOIN customer c ON c.id = r.customer_id
                    WHERE c.channel = 'web' AND c.address = :name) both_sides
                ORDER BY at DESC, mine LIMIT 60""").param("name", name)
                .query((rs, n) -> new Bubble(rs.getBoolean(1), rs.getString(2))).list().reversed();
        boolean typing = db.sql("""
                SELECT EXISTS (SELECT 1 FROM message m JOIN customer c ON c.id = m.customer_id
                WHERE c.channel = 'web' AND c.address = ? AND m.status = 'NEW')""").param(name).query(Boolean.class).single();
        return Map.of("bubbles", bubbles, "typing", typing);
    }
}
