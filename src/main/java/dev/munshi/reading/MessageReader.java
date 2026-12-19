package dev.munshi.reading;

import dev.munshi.ai.AiCallLog;
import dev.munshi.amount.Amount;
import dev.munshi.amount.AmountParser;
import dev.munshi.catalogue.Sound;
import dev.munshi.reading.ReadMessage.Line;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The first of the two jobs the language model has: split a message into intent, items and amounts. */
@Component
public class MessageReader {

    private final ChatClient chat;
    private final SystemMessage instructions;

    public MessageReader(ChatClient.Builder builder, AiCallLog log,
                         @Value("classpath:prompts/read-message.txt") Resource prompt) throws IOException {
        this.chat = builder.clone().defaultAdvisors(log).build();
        this.instructions = new SystemMessage(prompt.getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * Ready-made message objects are used instead of {@code .user(text)} because that method treats the text as a
     * template, and a customer who types a curly bracket must not be able to break anything.
     */
    public ReadMessage read(String message) {
        ReadMessage answer = chat.prompt()
                .messages(instructions, new UserMessage("Message:\n" + message))
                .advisors(a -> a.param(AiCallLog.TASK, "read"))
                .call()
                .entity(ReadMessage.class, spec -> spec.useProviderStructuredOutput());
        if (answer == null || answer.intent() == null) {
            throw new IllegalStateException("The model gave no usable answer");
        }
        return grounded(answer, message);
    }

    /**
     * The model must copy, so everything it returns has to be in the message. An item that is not there was made up
     * and is dropped. An amount that is not there becomes "not said", and the customer is asked.
     */
    static ReadMessage grounded(ReadMessage answer, String message) {
        Set<String> said = new HashSet<>(Sound.words(message));
        Set<String> sounds = new HashSet<>();
        said.forEach(w -> sounds.add(Sound.key(w)));
        String squeezed = String.join("", Sound.words(message));
        List<Line> kept = new ArrayList<>();
        for (Line line : answer.items()) {
            if (line == null || line.item() == null || Sound.words(line.item()).isEmpty()) {
                continue;
            }
            List<String> item = Sound.words(line.item());
            boolean real = item.stream().allMatch(w -> sounds.contains(Sound.key(w)) || squeezed.contains(w));
            if (!real) {
                continue;
            }
            String amount = line.amount() == null ? "" : line.amount().strip();
            boolean amountReal = sameAmountIn(message, amount) || Sound.words(amount).stream()
                    .allMatch(w -> sounds.contains(Sound.key(w)) || w.chars().anyMatch(Character::isDigit) && squeezed.contains(w));
            // "kapde dhone ka powder" with the amount "surf excel 1": the brand belongs to the product
            String brand = String.join(" ", AmountParser.otherWords(amount).stream()
                    .filter(w -> sounds.contains(Sound.key(w)) && !item.contains(w)).toList());
            kept.add(new Line((line.item().strip() + " " + brand).strip(), amountReal ? amount : "",
                    line.action() == null ? ReadMessage.Action.ADD : line.action()));
        }
        return new ReadMessage(answer.intent(), kept);
    }

    /** "aadha kilo" for a message that says "आधा किलो" is copied badly, but it is the same amount. */
    private static boolean sameAmountIn(String message, String amount) {
        Optional<Amount> read = AmountParser.parse(amount);
        if (read.isEmpty()) {
            return false;
        }
        List<String> words = List.of(message.strip().split("\\s+"));
        for (int from = 0; from < words.size(); from++) {
            for (int to = from + 1; to <= Math.min(words.size(), from + 4); to++) {
                if (AmountParser.parse(String.join(" ", words.subList(from, to))).equals(read)) {
                    return true;
                }
            }
        }
        return false;
    }
}
