package dev.munshi.evals;

import dev.munshi.reading.ReadMessage.Intent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** One message and what should come out of it. See evals/messages.txt for the format. */
record Case(Intent intent, String message, List<Expected> expected, Set<String> boughtBefore) {

    enum Kind { ITEM, WHICH, MUCH, NONE, REMOVE, CHANGE, PRICE }

    /** @param quantity 0 when it does not matter */
    record Expected(Kind kind, Set<String> skus, int quantity) {
    }

    static List<Case> load(Path file, String split) throws IOException {
        return Files.readAllLines(file).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#"))
                .map(l -> l.split("\\|", -1))
                .filter(p -> p[0].strip().equals(split))
                .map(Case::parse).toList();
    }

    private static Case parse(String[] parts) {
        List<Expected> lines = Arrays.stream(parts[3].split(";")).map(String::strip).filter(s -> !s.isEmpty()).map(Case::line).toList();
        Set<String> before = parts.length < 5 || parts[4].isBlank() ? Set.of()
                : Arrays.stream(parts[4].split(",")).map(String::strip).collect(Collectors.toSet());
        return new Case(Intent.valueOf(parts[1].strip()), parts[2].strip(), lines, before);
    }

    private static Expected line(String text) {
        String[] words = text.split("\\s+");
        return switch (words[0]) {
            case "WHICH", "MUCH", "REMOVE", "PRICE" -> new Expected(Kind.valueOf(words[0]), Set.of(words[1].split(",")), 0);
            case "CHANGE" -> new Expected(Kind.CHANGE, Set.of(words[1]), Integer.parseInt(words[2]));
            case "NONE" -> new Expected(Kind.NONE, Set.of(), 0);
            default -> new Expected(Kind.ITEM, Set.of(words[0]), Integer.parseInt(words[1]));
        };
    }

    /** "Remove the milk" only makes sense if there is milk in the order. */
    Set<String> inOrder() {
        return expected.stream().filter(e -> e.kind() == Kind.REMOVE || e.kind() == Kind.CHANGE)
                .flatMap(e -> e.skus().stream()).collect(Collectors.toSet());
    }
}
