package dev.munshi;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Plays the language model in tests: it gives prepared answers, so tests are fast and always the same. */
class FakeModel implements ChatModel {

    private final Map<String, String> answers = new ConcurrentHashMap<>();
    final AtomicInteger choosing = new AtomicInteger();
    volatile boolean down;

    /** The next answer for a message, written as intent and then item/amount/action. */
    void reads(String message, String intent, String... lines) {
        List<String> items = new ArrayList<>();
        for (String line : lines) {
            String[] p = line.split("/", -1);
            items.add("{\"item\":\"%s\",\"amount\":\"%s\",\"action\":\"%s\"}".formatted(p[0], p[1], p.length > 2 ? p[2] : "ADD"));
        }
        answers.put("Message:\n" + message, "{\"intent\":\"" + intent + "\",\"items\":[" + String.join(",", items) + "]}");
    }

    /** A free text answer to the shopkeeper, without using any tool. */
    void says(String question, String answer) {
        answers.put(question, answer);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        if (down) {
            throw new IllegalStateException("model is away");
        }
        String asked = prompt.getUserMessage().getText();
        String answer = answers.entrySet().stream().filter(e -> asked.startsWith(e.getKey())).map(Map.Entry::getValue).findFirst()
                .orElse(null);
        if (asked.startsWith("Customer's words:")) {
            choosing.incrementAndGet();
            answer = "{\"fits\":[]}";
        }
        if (answer == null) {
            throw new IllegalStateException("No prepared answer for: " + asked);
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
    }

    @Override
    public ChatOptions getOptions() {
        return ChatOptions.builder().build();
    }

    /** Vectors without any meaning: tests must not depend on what a real embedding model finds similar. */
    static class Embeddings implements EmbeddingModel {

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            List<Embedding> all = new ArrayList<>();
            for (int i = 0; i < request.getInstructions().size(); i++) {
                all.add(new Embedding(new float[]{1, request.getInstructions().get(i).length()}, i));
            }
            return new EmbeddingResponse(all);
        }

        @Override
        public float[] embed(Document document) {
            return new float[]{1, document.getText().length()};
        }
    }
}
