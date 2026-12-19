package dev.munshi.evals;

import dev.munshi.ai.AiCallLog;
import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.MeaningSearch;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.config.MunshiProperties;
import dev.munshi.evals.Case.Kind;
import dev.munshi.evals.Result.Got;
import dev.munshi.order.LineMaker;
import dev.munshi.reading.MessageReader;
import dev.munshi.reading.ProductChooser;
import dev.munshi.reading.ProductFinder;
import dev.munshi.reading.ProductFinder.Found;
import dev.munshi.reading.ReadMessage;
import dev.munshi.reading.ReadMessage.Action;
import dev.munshi.reading.ReadMessage.Intent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The app's own way of reading orders, next to simpler ways of doing the same job. All get the same messages. */
@Component
@Profile("evals")
class Systems {

    @FunctionalInterface
    interface Finder {
        Found find(String item, Set<Long> preferred);
    }

    private record ModelLine(String sku, int quantity, Action action) {
    }

    private record ModelAnswer(Intent intent, List<ModelLine> items) {
    }

    private final Catalogue catalogue;
    private final Map<String, Product> bySku;
    private final MessageReader reader;
    private final ProductFinder finder;
    private final ProductChooser chooser;
    private final WordSearch words;
    private final MeaningSearch meaning;
    private final MunshiProperties properties;
    private final ChatClient chat;

    Systems(Catalogue catalogue, MessageReader reader, ProductFinder finder, ProductChooser chooser, WordSearch words,
            MeaningSearch meaning, MunshiProperties properties, ChatClient.Builder builder, AiCallLog log) {
        this.catalogue = catalogue;
        this.bySku = catalogue.all().stream().collect(Collectors.toMap(Product::sku, Function.identity()));
        this.reader = reader;
        this.finder = finder;
        this.chooser = chooser;
        this.words = words;
        this.meaning = meaning;
        this.properties = properties;
        this.chat = builder.clone().defaultAdvisors(log).build();
    }

    Map<String, Function<Case, Result>> all() {
        VectorStore englishNames = meaning.build(Product::name);
        int k = properties.search().candidates();
        Map<String, Function<Case, Result>> systems = new LinkedHashMap<>();
        systems.put("1 model alone", this::modelAlone);
        systems.put("2 basic RAG", c -> withFinder(c, (item, preferred) ->
                new Found.One(catalogue.get(((Number) englishNames.similaritySearch(SearchRequest.builder()
                        .query(properties.search().queryPrefix() + item).topK(1).build())
                        .getFirst().getMetadata().get("product")).longValue()), false)));
        systems.put("3 meaning + chooser", c -> withFinder(c, (item, preferred) ->
                ProductFinder.settle(chooser.choose(item, meaning.similar(item, k)), preferred)));
        systems.put("4 words + chooser", c -> withFinder(c, (item, preferred) -> {
            List<Product> certain = words.certain(item);
            return ProductFinder.settle(certain.isEmpty() ? chooser.choose(item, words.similar(item, k)) : certain, preferred);
        }));
        systems.put("5 munshi", c -> withFinder(c, finder::find));
        return systems;
    }

    /** The whole catalogue goes into the prompt, and the model returns product codes and quantities itself. */
    private Result modelAlone(Case c) {
        String products = catalogue.all().stream().map(p -> "%s | %s | %s | %s".formatted(p.sku(), p.name(),
                p.loose() ? "loose, in " + p.unit() : "packet of " + p.packSize() + " " + p.unit(), String.join(", ", p.words())))
                .collect(Collectors.joining("\n"));
        long start = System.nanoTime();
        ModelAnswer answer = chat.prompt().messages(new SystemMessage("""
                You read messages that customers send to a small Indian grocery shop, in Hindi, English or a mix.
                intent is ORDER, REPEAT (same as last time), PRICE, BALANCE (how much they owe), CANCEL (whole order), GREETING or OTHER.
                For every item return the sku from the list, the quantity in GRAM, ML or PIECE (2 packets of 500 ML are 1000), and the action ADD, REMOVE or CHANGE.
                If the words fit several products, or the quantity of a loose product is not said, use quantity 0.
                If the shop does not sell it, use the sku NONE.
                %s
                Products: sku | name | how it is sold | also called
                """.formatted(c.boughtBefore().isEmpty() ? "" : "This customer usually buys: " + c.boughtBefore()) + products),
                        new UserMessage("Message:\n" + c.message()))
                .options(OllamaChatOptions.builder().numCtx(12288))
                .advisors(a -> a.param(AiCallLog.TASK, "eval-model-alone"))
                .call().entity(ModelAnswer.class, spec -> spec.useProviderStructuredOutput());
        List<Got> lines = answer == null || answer.items() == null ? List.of() : answer.items().stream().map(line -> got(c, line)).toList();
        if (answer != null && answer.intent() != Intent.ORDER && answer.intent() != Intent.PRICE) {
            lines = List.of();
        } else if (answer != null && answer.intent() == Intent.PRICE) {
            lines = lines.isEmpty() ? lines : List.of(new Got(Kind.PRICE,
                    answer.items().stream().map(ModelLine::sku).collect(Collectors.toSet()), 0));
        }
        return new Result(answer == null ? null : answer.intent(), lines, false, (System.nanoTime() - start) / 1_000_000);
    }

    /** Changing something that is not in the order adds it, exactly as the app does. */
    private static Kind kind(Case c, Action action, String sku) {
        return action == Action.CHANGE && c.inOrder().contains(sku) ? Kind.CHANGE : Kind.ITEM;
    }

    private Got got(Case c, ModelLine line) {
        Product product = bySku.get(line.sku());
        if (product == null) {
            return new Got(Kind.NONE, Set.of(), 0);
        }
        Set<String> sku = Set.of(line.sku());
        if (line.action() == Action.REMOVE) {
            return new Got(Kind.REMOVE, sku, 0);
        }
        if (line.quantity() <= 0) {
            // It may not know which one or how much: for a product whose word is shared, count it as "which".
            Set<String> sameWord = bySku.values().stream().filter(p -> p.words().stream().anyMatch(product.words()::contains))
                    .map(Product::sku).collect(Collectors.toSet());
            return sameWord.size() > 1 ? new Got(Kind.WHICH, sameWord, 0) : new Got(Kind.MUCH, sku, 0);
        }
        return new Got(kind(c, line.action(), line.sku()), sku, line.quantity());
    }

    private Result withFinder(Case c, Finder find) {
        long start = System.nanoTime();
        ReadMessage read = reader.read(c.message());
        List<Got> lines = switch (read.intent()) {
            case ORDER -> read.items().stream().map(item -> {
                Set<Long> preferred = ids(item.action() == Action.ADD ? c.boughtBefore() : c.inOrder());
                return got(c, item, find.find(item.item(), preferred));
            }).toList();
            case PRICE -> read.items().isEmpty() ? List.<Got>of() : List.of(new Got(Kind.PRICE, read.items().stream()
                    .flatMap(item -> products(find.find(item.item(), Set.of())).stream()).map(Product::sku)
                    .collect(Collectors.toSet()), 0));
            default -> List.<Got>of();
        };
        boolean flagged = read.intent() == Intent.ORDER && !words.skipped(c.message(),
                read.items().stream().map(i -> i.item() + " " + i.amount()).toList()).isEmpty();
        return new Result(read.intent(), lines, flagged, (System.nanoTime() - start) / 1_000_000);
    }

    private Got got(Case c, ReadMessage.Line item, Found found) {
        return switch (found) {
            case Found.Nothing ignored -> new Got(Kind.NONE, Set.of(), 0);
            case Found.Several several -> new Got(Kind.WHICH, several.options().stream().map(Product::sku).collect(Collectors.toSet()), 0);
            case Found.One one -> {
                Set<String> sku = Set.of(one.product().sku());
                if (item.action() == Action.REMOVE) {
                    yield new Got(Kind.REMOVE, sku, 0);
                }
                LineMaker.Result quantity = LineMaker.quantity(item.amount(), one.product());
                yield quantity.units() == null ? new Got(Kind.MUCH, sku, 0)
                        : new Got(kind(c, item.action(), one.product().sku()), sku, quantity.units());
            }
        };
    }

    private static List<Product> products(Found found) {
        return switch (found) {
            case Found.Nothing ignored -> List.of();
            case Found.One one -> List.of(one.product());
            case Found.Several several -> several.options();
        };
    }

    private Set<Long> ids(Set<String> skus) {
        return skus.stream().map(s -> bySku.get(s).id()).collect(Collectors.toSet());
    }
}
