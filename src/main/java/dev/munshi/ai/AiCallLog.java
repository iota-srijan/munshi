package dev.munshi.ai;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A Spring AI advisor: code that wraps every call to the model, like a filter wraps a web request.
 * This one writes down what each call took and answered, so that a strange order can be explained a week later.
 */
@Component
public class AiCallLog implements CallAdvisor {

    /** The advisor parameter that says what the call was for. */
    public static final String TASK = "munshi.task";

    private final JdbcClient db;

    public AiCallLog(JdbcClient db) {
        this.db = db;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        String task = String.valueOf(request.context().getOrDefault(TASK, "other"));
        long start = System.nanoTime();
        try {
            ChatClientResponse response = chain.nextCall(request);
            save(task, start, response.chatResponse(), true, null);
            return response;
        } catch (RuntimeException e) {
            save(task, start, null, false, e.toString());
            throw e;
        }
    }

    private void save(String task, long start, ChatResponse response, boolean ok, String error) {
        var usage = response == null ? null : response.getMetadata().getUsage();
        String answer = response == null || response.getResult() == null ? error : response.getResult().getOutput().getText();
        db.sql("""
                INSERT INTO ai_call (task, model, prompt_tokens, answer_tokens, millis, ok, answer)
                VALUES (?, ?, ?, ?, ?, ?, ?)""")
                .params(task, response == null ? null : response.getMetadata().getModel(),
                        usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens(),
                        (System.nanoTime() - start) / 1_000_000, ok, answer)
                .update();
    }

    @Override
    public String getName() {
        return "ai-call-log";
    }

    /** Outermost, so the measured time includes everything the other advisors do. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
