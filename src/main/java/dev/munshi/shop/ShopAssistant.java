package dev.munshi.shop;

import dev.munshi.ai.AiCallLog;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** "Aaj kitni bikri hui?" The model picks a tool, the tool asks the database, and the model puts the result into words. */
@Service
public class ShopAssistant {

    /** @param lookups which tools were used and what they returned, so the shopkeeper can compare */
    public record Answer(String text, List<String> lookups) {
    }

    private static final SystemMessage INSTRUCTIONS = new SystemMessage("""
            You help the owner of a small Indian grocery shop. Answer questions about sales, products and khata (customer credit).
            Always use a tool to look up numbers, also when a similar question was answered before. Never calculate or guess a number.
            Answer in one or two short sentences, in the language of the question. Write money exactly as the tool returns it.
            You can only look things up. For a request to change something, and for any other topic, use the tool cannotDo.
            """);
    private static final Pattern MONEY = Pattern.compile(
            "(?:₹|rs\\.?|inr)\\s*([\\d,]+(?:\\.\\d+)?)|([\\d,]+(?:\\.\\d+)?)\\s*(?:rupaye|rupees|rupee|रुपये)", Pattern.CASE_INSENSITIVE);

    static final String CANNOT = "I can only look things up here: sales, products, prices and khata. Nothing was changed.";

    private final ChatClient chat;
    private final ChatMemory memory;
    private final ToolCallback[] tools;

    public ShopAssistant(ChatClient.Builder builder, AiCallLog log, ShopTools tools, ChatMemory memory) {
        this.chat = builder.clone().defaultAdvisors(log).build();
        this.memory = memory;
        this.tools = ToolCallbacks.from(tools);
    }

    /**
     * A model can say "done, the khata is zero now" without having done anything. So an answer for which nothing was
     * looked up is never shown: the model gets a second chance, and then the shopkeeper gets a fixed sentence.
     */
    public Answer ask(String conversation, String question) {
        String asked = withEarlierQuestions(conversation, question);
        Answer answer = attempt(asked);
        if (answer.lookups().isEmpty()) {
            answer = attempt(asked + "\n(Use one of the tools for this.)");
        }
        memory.add(conversation, new UserMessage(question));
        boolean nothingRead = answer.lookups().stream().allMatch(l -> l.startsWith("cannotDo"));
        return nothingRead ? new Answer(CANNOT, List.of()) : answer;
    }

    /**
     * Earlier questions are needed for "and yesterday?". Earlier answers are left out on purpose: with Spring AI's usual
     * memory advisor the model saw its own old answers, without the lookups behind them, and from the second question on
     * it stopped using tools and just wrote more sentences like those.
     */
    private String withEarlierQuestions(String conversation, String question) {
        List<String> earlier = memory.get(conversation).stream().map(Message::getText).toList();
        if (earlier.isEmpty()) {
            return question;
        }
        return question + "\n\n(Asked before this, only to understand words like \"and yesterday?\": "
                + String.join(" / ", earlier.subList(Math.max(0, earlier.size() - 2), earlier.size())) + ")";
    }

    private Answer attempt(String question) {
        List<String> used = Collections.synchronizedList(new ArrayList<>());
        List<String> results = Collections.synchronizedList(new ArrayList<>());
        ToolCallback[] watched = Arrays.stream(tools).map(t -> new Watched(t, used, results)).toArray(ToolCallback[]::new);
        String text = chat.prompt()
                .messages(INSTRUCTIONS, new UserMessage(question))
                .toolCallbacks(watched)
                .advisors(a -> a.param(AiCallLog.TASK, "assistant"))
                .call().content();
        return new Answer(checked(text == null ? "" : text, results), List.copyOf(used));
    }

    /**
     * Every rupee amount in the answer has to come from a tool. If one does not, the model made it up or added
     * something, and the plain tool result is shown instead.
     */
    static String checked(String text, List<String> results) {
        Set<String> known = results.stream().flatMap(r -> amounts(r).stream()).collect(Collectors.toSet());
        if (known.containsAll(amounts(text))) {
            return text;
        }
        return results.isEmpty() ? "I could not look that up, so I will not guess a number."
                : "I could not put this into words safely. This is what the books say: " + String.join(" ", results);
    }

    private static Set<String> amounts(String text) {
        return MONEY.matcher(text).results().map(r -> r.group(1) != null ? r.group(1) : r.group(2))
                .map(a -> a.replace(",", "").replaceAll("\\.0+$", "")).collect(Collectors.toSet());
    }

    /** Remembers which tools ran and what they returned. */
    private record Watched(ToolCallback tool, List<String> used, List<String> results) implements ToolCallback {
        @Override
        public ToolDefinition getToolDefinition() {
            return tool.getToolDefinition();
        }

        @Override
        public String call(String input) {
            String result = tool.call(input);
            used.add(tool.getToolDefinition().name() + " " + input.replaceAll("\\s+", "") + " = " + result);
            results.add(result);
            return result;
        }
    }
}
