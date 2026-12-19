package dev.munshi.channel;

import dev.munshi.conversation.Inbox;
import dev.munshi.conversation.Worker;
import org.springframework.stereotype.Component;

/** The one door for messages, whichever chat service they come from. */
@Component
public class Incoming {

    private static final int LONGEST = 1000;

    private final Inbox inbox;
    private final Worker worker;

    public Incoming(Inbox inbox, Worker worker) {
        this.inbox = inbox;
        this.worker = worker;
    }

    /** @return false if the message was empty or had been delivered before */
    public boolean accept(String channel, String address, String name, String externalId, String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        boolean fresh = inbox.save(channel, address, name, externalId, text.length() > LONGEST ? text.substring(0, LONGEST) : text);
        worker.wake();
        return fresh;
    }
}
