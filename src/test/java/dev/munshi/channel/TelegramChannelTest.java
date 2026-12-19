package dev.munshi.channel;

import com.sun.net.httpserver.HttpServer;
import dev.munshi.config.MunshiProperties;
import dev.munshi.conversation.Outbox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Talks to a small stand-in for Telegram's server. The real one needs a bot token and was not used. */
class TelegramChannelTest {

    private final Incoming incoming = Mockito.mock(Incoming.class);
    private final Outbox outbox = Mockito.mock(Outbox.class);
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile boolean broken;
    private HttpServer server;
    private TelegramChannel channel;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI() + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String query = String.valueOf(exchange.getRequestURI().getQuery());
            String body = query.contains("offset=0") ? """
                    {"ok":true,"result":[
                      {"update_id":41,"message":{"message_id":1,"date":1,"chat":{"id":99,"type":"private","first_name":"Asha"},"text":"2 maggi"}},
                      {"update_id":42,"message":{"message_id":2,"date":1,"chat":{"id":-5,"type":"group","title":"x"},"text":"not for us"}}]}"""
                    : "{\"ok\":true,\"result\":[]}";
            if (query.contains("offset=43")) {
                sleep();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(broken ? 500 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        channel = new TelegramChannel(new MunshiProperties("Shop", "x", null, new MunshiProperties.Telegram("SECRET",
                "http://localhost:" + server.getAddress().getPort())), incoming, outbox);
    }

    @AfterEach
    void stop() {
        channel.stop();
        server.stop(0);
    }

    @Test
    void takesPrivateMessagesAndThenAsksOnlyForNewerOnes() {
        channel.start();
        await().until(() -> requests.stream().anyMatch(r -> r.contains("offset=43")));
        verify(incoming).accept("telegram", "99", "Asha", "41", "2 maggi");
        verify(incoming, never()).accept(any(), eq("-5"), any(), any(), any());
    }

    @Test
    void aReplyIsMarkedAsSentOnlyAfterTelegramTookIt() {
        when(outbox.unsent(eq("telegram"), anyInt())).thenReturn(List.of(new Outbox.Unsent(7, "99", "Likh liya")));
        broken = true;
        channel.sendReplies();
        verify(outbox, never()).markSent(anyLong());
        broken = false;
        channel.sendReplies();
        verify(outbox).markSent(7);
        assertThat(requests.getLast()).contains("/sendMessage", "\"chat_id\":\"99\"", "Likh liya");
    }

    @Test
    void theBotTokenNeverReachesTheLog() {
        assertThat(TelegramChannel.hideToken(new RuntimeException("I/O error on GET \"http://x/botSECRET/getUpdates\"")))
                .doesNotContain("SECRET");
    }

    private static void sleep() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
