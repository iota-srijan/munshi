package dev.munshi.reading;

import dev.munshi.catalogue.MeaningSearch;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.config.MunshiProperties;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Decides which product "doodh" is. Cheapest and surest way first:
 * <ol>
 *   <li>The shop knows every word of the phrase: no AI needed.
 *   <li>Otherwise two searches suggest candidates, and the model says which of those could be meant.
 *   <li>Several remain: take the one this customer always buys, or else ask.
 * </ol>
 */
@Component
public class ProductFinder {

    public sealed interface Found {
        /** @param usual true if it was picked because the customer always buys it */
        record One(Product product, boolean usual) implements Found {
        }

        record Several(List<Product> options) implements Found {
        }

        record Nothing() implements Found {
        }
    }

    private static final int MOST_OPTIONS = 5;

    private final WordSearch words;
    private final MeaningSearch meaning;
    private final ProductChooser chooser;
    private final int candidates;

    public ProductFinder(WordSearch words, MeaningSearch meaning, ProductChooser chooser, MunshiProperties properties) {
        this.words = words;
        this.meaning = meaning;
        this.chooser = chooser;
        this.candidates = properties.search().candidates();
    }

    /** @param boughtBefore products this customer has had confirmed in the past */
    public Found find(String item, Set<Long> boughtBefore) {
        List<Product> fitting = words.certain(item);
        if (fitting.isEmpty()) {
            fitting = doubleCheck(item,
                    chooser.choose(item, merge(words.similar(item, candidates), meaning.similar(item, candidates))));
        }
        return settle(fitting, boughtBefore);
    }

    /**
     * "kapde dhone ka powder surf excel": if the model picks Tide although the customer said a name that only Surf Excel
     * has, neither is trusted and the customer is asked. An empty choice stays empty, because "patanjali ghee" also
     * contains a word that only one product has.
     */
    private List<Product> doubleCheck(String item, List<Product> chosen) {
        List<Product> named = words.named(item);
        if (chosen.isEmpty() || named.isEmpty() || chosen.stream().anyMatch(named::contains)) {
            return chosen;
        }
        return Stream.concat(named.stream(), chosen.stream()).toList();
    }

    public static Found settle(List<Product> fitting, Set<Long> boughtBefore) {
        if (fitting.isEmpty()) {
            return new Found.Nothing();
        }
        if (fitting.size() == 1) {
            return new Found.One(fitting.getFirst(), false);
        }
        List<Product> usual = fitting.stream().filter(p -> boughtBefore.contains(p.id())).toList();
        if (usual.size() == 1) {
            return new Found.One(usual.getFirst(), true);
        }
        return new Found.Several(fitting.stream().limit(MOST_OPTIONS).toList());
    }

    /**
     * Reciprocal rank fusion: a product earns 1 / (60 + rank) from each list. The two searches score on different
     * scales, and using only the rank avoids having to compare them.
     */
    private List<Product> merge(List<Product> a, List<Product> b) {
        Map<Product, Double> score = new HashMap<>();
        for (List<Product> list : List.of(a, b)) {
            for (int rank = 0; rank < list.size(); rank++) {
                score.merge(list.get(rank), 1.0 / (60 + rank), Double::sum);
            }
        }
        return score.entrySet().stream()
                .sorted(Map.Entry.<Product, Double>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(e -> e.getKey().id()))
                .limit(candidates).map(Map.Entry::getKey).toList();
    }
}
