package dev.munshi.conversation;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Handles messages one after another, in the order they came. One thread is enough: a shop gets a few hundred messages
 * a day, the local model answers one question at a time anyway, and order matters within a chat.
 * Nothing is kept in memory, so after a crash the remaining messages are simply still there.
 */
@Component
public class Worker {

    private static final Logger log = LoggerFactory.getLogger(Worker.class);
    private static final int ATTEMPTS = 3;

    private final Inbox inbox;
    private final Conversation conversation;
    private final Outbox outbox;
    private final Replies replies;
    private final TransactionTemplate transaction;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("messages").factory());

    public Worker(Inbox inbox, Conversation conversation, Outbox outbox, Replies replies, TransactionTemplate transaction) {
        this.inbox = inbox;
        this.conversation = conversation;
        this.outbox = outbox;
        this.replies = replies;
        this.transaction = transaction;
    }

    /** Called right after a message was saved, so nobody waits for the next scheduled round. */
    public void wake() {
        thread.submit(this::drain);
    }

    /** Finds what a crash or a failure left behind. */
    @Scheduled(fixedDelayString = "${munshi.retry-every:5s}")
    public void retry() {
        wake();
    }

    private void drain() {
        Optional<Message> next;
        while (!Thread.currentThread().isInterrupted() && (next = inbox.next()).isPresent()) {
            if (!handle(next.get())) {
                return;     // probably the model is away; the next round tries again
            }
        }
    }

    private boolean handle(Message message) {
        try {
            Conversation.Step step = conversation.plan(message);
            // The change, the reply and "done" are saved together or not at all.
            transaction.executeWithoutResult(tx -> finish(message, step.run()));
            return true;
        } catch (RuntimeException e) {
            log.warn("Message {} failed (attempt {})", message.id(), message.attempts() + 1, e);
            if (message.attempts() + 1 >= ATTEMPTS) {
                transaction.executeWithoutResult(tx ->
                        finish(message, new Conversation.Outcome(replies.passedOn(), "Could not be read automatically")));
                return true;
            }
            inbox.failed(message.id());
            return false;
        }
    }

    private void finish(Message message, Conversation.Outcome outcome) {
        outbox.send(message.customerId(), message.id(), outcome.reply());
        if (outcome.needsPerson() == null) {
            inbox.done(message.id());
        } else {
            inbox.needsPerson(message.id(), outcome.needsPerson());
        }
    }

    @PreDestroy
    void stop() {
        thread.shutdownNow();
    }
}
