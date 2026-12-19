package dev.munshi.evals;

import dev.munshi.evals.Result.Verdict;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Runs the test messages through the real model and prints a table.
 * {@code scripts\evals.cmd dev} while changing things, {@code scripts\evals.cmd test} for the numbers that count.
 */
@Component
@Profile("evals")
class EvalRunner implements ApplicationRunner {

    private final Systems systems;
    private final ApplicationContext context;
    private final String split;
    private final String only;

    EvalRunner(Systems systems, ApplicationContext context, @Value("${split:dev}") String split, @Value("${only:}") String only) {
        this.systems = systems;
        this.context = context;
        this.split = split;
        this.only = only;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<Case> cases = Case.load(Path.of("evals/messages.txt"), split);
        StringBuilder table = new StringBuilder("""
                | System | Right | Safe miss | Silent mistake | Intent right | Median time | Slowest |
                |---|---|---|---|---|---|---|
                """);
        StringBuilder misses = new StringBuilder();
        for (Map.Entry<String, Function<Case, Result>> system : systems.all().entrySet()) {
            if (!only.isBlank() && !system.getKey().contains(only)) {
                continue;
            }
            // The first call loads the model into the graphics card and is not typical.
            system.getValue().apply(cases.getFirst());
            int[] count = new int[Verdict.values().length];
            int intents = 0;
            List<Long> times = new ArrayList<>();
            misses.append("\n### ").append(system.getKey()).append("\n\n");
            for (Case c : cases) {
                Result result;
                try {
                    result = system.getValue().apply(c);
                } catch (RuntimeException e) {
                    result = new Result(null, List.of(), false, 0);
                }
                Verdict verdict = result.intent() == null ? Verdict.SAFE_MISS : result.judge(c);
                count[verdict.ordinal()]++;
                intents += result.intent() == c.intent() ? 1 : 0;
                times.add(result.millis());
                if (verdict != Verdict.RIGHT) {
                    misses.append("- **").append(verdict).append("** `").append(c.message()).append("`<br>wanted ").append(c.intent())
                            .append(" ").append(text(c.expected())).append("<br>got ").append(result.intent()).append(" ")
                            .append(text(result.lines())).append(result.flagged() ? " (shopkeeper warned)" : "").append("\n");
                }
            }
            times.sort(null);
            int n = cases.size();
            table.append("| %s | %d of %d (%d%%) | %d | %d | %d of %d | %.1f s | %.1f s |%n".formatted(system.getKey(),
                    count[0], n, Math.round(100.0 * count[0] / n), count[1], count[2], intents, n,
                    times.get(n / 2) / 1000.0, times.getLast() / 1000.0));
            System.out.println(table);
        }
        Path report = Path.of("evals", "results-" + split + (only.isBlank() ? "" : "-" + only.strip()) + ".md");
        Files.writeString(report, "# Eval results, " + split + " messages\n\n" + cases.size() + " messages.\n\n" + table
                + "\n## Everything that was not right\n" + misses);
        System.out.println(misses);
        System.out.println("Saved to " + report.toAbsolutePath());
        System.exit(SpringApplication.exit(context));
    }

    private static String text(List<?> lines) {
        return lines.toString().replaceAll("(Expected|Got)\\[kind=(\\w+), skus=\\[([^\\]]*)\\], quantity=(\\d+)\\]", "$2 $3 $4");
    }
}
