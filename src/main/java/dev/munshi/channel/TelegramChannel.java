package dev.munshi.channel;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.munshi.config.MunshiProperties;
import dev.munshi.conversation.Outbox;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Real chats, through a Telegram bot. It asks Telegram for new messages (long polling) instead of being called by
 * Telegram, so it works from a shop's laptop without a public address. Starts only when a bot token is configured.
 */
@Component
@ConditionalOnExpression("!'${munshi.telegram.token:}'.isBlank()")
public class TelegramChannel {

    private static final Logger log = LoggerFactory.getLogger(TelegramChannel.class);
    private static final int WAIT_SECONDS = 25;

    record Updates(boolean ok, List<Update> result) {
    }

    record Update(@JsonProperty("update_id") long id, ChatMessage message) {
    }

    record ChatMessage(Chat chat, String text) {
    }

    record Chat(long id, @JsonProperty("first_name") String firstName, @JsonProperty("last_name") String lastName, String type) {
        String name() {
            String full = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).strip();
            return full.isEmpty() ? "Customer " + id : full;
        }
    }

    private final RestClient telegram;
    private final Incoming incoming;
    private final Outbox outbox;
    private volatile Thread poller;

    public TelegramChannel(MunshiProperties properties, Incoming incoming, Outbox outbox) {
        JdkClientHttpRequestFactory http = new JdkClientHttpRequestFactory();
        http.setReadTimeout(Duration.ofSeconds(WAIT_SECONDS + 10));
        this.telegram = RestClient.builder().requestFactory(http)
                .baseUrl(properties.telegram().url() + "/bot" + properties.telegram().token()).build();
        this.incoming = incoming;
        this.outbox = outbox;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        poller = Thread.ofVirtual().name("telegram").start(this::poll);
    }

    private void poll() {
        long after = 0;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                Updates updates = telegram.get()
                        .uri("/getUpdates?timeout={t}&offset={o}", WAIT_SECONDS, after).retrieve().body(Updates.class);
                for (Update update : updates == null || updates.result() == null ? List.<Update>of() : updates.result()) {
                    accept(update);
                    // Asking for a higher offset tells Telegram to forget this message, so it moves only after the
                    // message is in our database. A crash in between brings it again, and the inbox ignores the copy.
                    after = update.id() + 1;
                }
            } catch (RuntimeException e) {
                log.warn("Telegram is not reachable, trying again soon: {}", hideToken(e));
                try {
                    Thread.sleep(Duration.ofSeconds(5));
                } catch (InterruptedException stopped) {
                    return;
                }
            }
        }
    }

    private void accept(Update update) {
        ChatMessage message = update.message();
        if (message == null || !"private".equals(message.chat().type())) {
            return;
        }
        String text = message.text() == null ? "(photo or voice message)" : message.text();
        incoming.accept("telegram", Long.toString(message.chat().id()), message.chat().name(), Long.toString(update.id()), text);
    }

    /** If the app dies after sending and before marking, the customer gets the reply twice. Never getting it would be worse. */
    @Scheduled(fixedDelay = 500)
    public void sendReplies() {
        for (Outbox.Unsent reply : outbox.unsent("telegram", 20)) {
            try {
                telegram.post().uri("/sendMessage").body(Map.of("chat_id", reply.address(), "text", reply.body()))
                        .retrieve().toBodilessEntity();
                outbox.markSent(reply.id());
            } catch (RuntimeException e) {
                log.warn("Reply {} could not be sent yet: {}", reply.id(), hideToken(e));
                return;
            }
        }
    }

    /** The bot token is part of every address, so error texts must not be logged as they are. */
    static String hideToken(Exception e) {
        return String.valueOf(e.getMessage()).replaceAll("/bot[^/\\s\"]+", "/bot***");
    }

    @PreDestroy
    void stop() {
        if (poller != null) {
            poller.interrupt();
        }
    }
}
