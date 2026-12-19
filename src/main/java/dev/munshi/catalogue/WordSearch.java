package dev.munshi.catalogue;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds products by the words the shop knows. No AI: it is exact, instant and free, and it knows when it does not know. */
@Component
public class WordSearch {

    private final Catalogue catalogue;

    public WordSearch(Catalogue catalogue) {
        this.catalogue = catalogue;
    }

    /**
     * Products for which <em>every</em> word of the phrase is explained by words the shop knows.
     * "amul doodh" gives both Amul milks; "nandini doodh" gives nothing, because nobody here knows "nandini".
     */
    public List<Product> certain(String phrase) {
        List<String> asked = Sound.keys(phrase);
        if (asked.isEmpty()) {
            return List.of();
        }
        List<Product> found = new ArrayList<>();
        for (Product product : catalogue.all()) {
            Set<Integer> explained = new HashSet<>();
            boolean matched = false;
            for (String word : product.words()) {
                List<String> known = Sound.keys(word);
                int at = indexOf(asked, known);
                if (at >= 0) {
                    matched = true;
                    for (int i = 0; i < known.size(); i++) {
                        explained.add(at + i);
                    }
                }
            }
            if (!matched) {
                continue;
            }
            // Once one of its words was said, words from its full name count as well: "aashirvaad 5 kg wala"
            List<String> name = Sound.keys(product.name());
            for (int i = 0; i < asked.size(); i++) {
                if (name.contains(asked.get(i))) {
                    explained.add(i);
                }
            }
            if (explained.size() == asked.size()) {
                found.add(product);
            }
        }
        return mostSpecific(asked, found);
    }

    /**
     * "brown bread" is also "bread". When some products are called exactly the whole phrase, those are the ones meant.
     */
    private static List<Product> mostSpecific(List<String> asked, List<Product> found) {
        List<Product> exact = found.stream()
                .filter(p -> p.words().stream().anyMatch(w -> Sound.keys(w).equals(asked))).toList();
        return exact.isEmpty() ? found : exact;
    }

    /** Products of which the phrase contains a word that no other product has. */
    public List<Product> named(String phrase) {
        List<String> asked = Sound.keys(phrase);
        Map<List<String>, List<Product>> owners = new HashMap<>();
        for (Product product : catalogue.all()) {
            product.words().stream().map(Sound::keys).distinct()
                    .forEach(k -> owners.computeIfAbsent(k, x -> new ArrayList<>()).add(product));
        }
        return owners.entrySet().stream().filter(e -> e.getValue().size() == 1 && indexOf(asked, e.getKey()) >= 0)
                .map(e -> e.getValue().getFirst()).distinct().toList();
    }

    /** Products with every word of the phrase in their full name: "milk" is in "Amul Gold Full Cream Milk 500 ml". */
    public List<Product> inName(String phrase) {
        List<String> asked = Sound.keys(phrase);
        return asked.isEmpty() ? List.of()
                : catalogue.all().stream().filter(p -> Sound.keys(p.name()).containsAll(asked)).toList();
    }

    /** The closest products by spelling, best first. Always returns something, so the result is a suggestion and not an answer. */
    public List<Product> similar(String phrase, int limit) {
        Set<String> asked = trigrams(String.join(" ", Sound.keys(phrase)));
        record Scored(Product product, double score) {
        }
        return catalogue.all().stream()
                .map(p -> new Scored(p, Math.max(overlap(asked, p.name()),
                        p.words().stream().mapToDouble(w -> overlap(asked, w)).max().orElse(0))))
                .filter(s -> s.score > 0.15)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(limit).map(Scored::product).toList();
    }

    /**
     * A check on the model that needs no model: a word the shop knows that is in the message, but in none of the parts
     * that were read from it. Something was probably skipped.
     */
    public List<Product> skipped(String message, List<String> partsRead) {
        Set<String> covered = new HashSet<>();
        partsRead.forEach(part -> Sound.words(part).forEach(w -> covered.add(Sound.key(w))));
        String rest = String.join(" ", Sound.words(message).stream().filter(w -> !covered.contains(Sound.key(w))).toList());
        return mentionedIn(rest).stream().limit(3).toList();
    }

    /** Products whose own words appear in a longer text. */
    public Set<Product> mentionedIn(String text) {
        List<String> keys = Sound.words(text).stream().map(Sound::key).toList();
        Set<Product> found = new LinkedHashSet<>();
        for (Product product : catalogue.all()) {
            for (String word : product.words()) {
                if (indexOf(keys, Sound.keys(word)) >= 0) {
                    found.add(product);
                }
            }
        }
        return found;
    }

    private static int indexOf(List<String> text, List<String> part) {
        return part.isEmpty() ? -1 : java.util.Collections.indexOfSubList(text, part);
    }

    private static double overlap(Set<String> asked, String word) {
        Set<String> other = trigrams(String.join(" ", Sound.keys(word)));
        long shared = asked.stream().filter(other::contains).count();
        return (double) shared / (asked.size() + other.size() - shared);
    }

    private static Set<String> trigrams(String text) {
        String padded = "  " + text + " ";
        Set<String> result = new HashSet<>();
        for (int i = 0; i + 3 <= padded.length(); i++) {
            result.add(padded.substring(i, i + 3));
        }
        return result;
    }
}
