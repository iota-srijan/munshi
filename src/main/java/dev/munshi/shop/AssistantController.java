package dev.munshi.shop;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssistantController {

    public record Question(String conversation, String text) {
    }

    private final ShopAssistant assistant;

    public AssistantController(ShopAssistant assistant) {
        this.assistant = assistant;
    }

    @PostMapping("/api/shop/ask")
    public ShopAssistant.Answer ask(@RequestBody Question question) {
        if (question.text() == null || question.text().isBlank()) {
            throw new IllegalArgumentException("Ask something");
        }
        return assistant.ask(question.conversation() == null ? "shop" : question.conversation(), question.text());
    }
}
