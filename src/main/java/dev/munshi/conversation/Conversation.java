package dev.munshi.conversation;

import dev.munshi.amount.AmountParser;
import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.Sound;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.config.MunshiProperties;
import dev.munshi.khata.Khata;
import dev.munshi.order.LineMaker;
import dev.munshi.order.NewLine;
import dev.munshi.order.Order;
import dev.munshi.order.OrderLine;
import dev.munshi.order.OrderLine.State;
import dev.munshi.order.OrderRepository;
import dev.munshi.order.OrderService;
import dev.munshi.reading.MessageReader;
import dev.munshi.reading.ProductFinder;
import dev.munshi.reading.ProductFinder.Found;
import dev.munshi.reading.ReadMessage;
import dev.munshi.reading.ReadMessage.Action;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Works out what to do about a message.
 * <p>
 * {@link #plan} may take seconds, because it asks the model, so it only reads. It returns a {@link Step}, which is fast
 * and runs inside a database transaction. A slow model therefore never holds a database connection or a lock.
 */
@Component
public class Conversation {

    /** @param reply what the customer gets, {@code needsPerson} a reason if the shopkeeper has to take over, or null */
    public record Outcome(String reply, String needsPerson) {
        static Outcome reply(String text) {
            return new Outcome(text, null);
        }
    }

    @FunctionalInterface
    public interface Step {
        Outcome run();
    }

    private static final Set<String> NO = Set.of("nahi", "nahin", "nai", "rehne", "rahne", "hata", "hatao", "cancel", "mat", "no",
            "नहीं", "रहने", "हटा");

    private final MessageReader reader;
    private final ProductFinder finder;
    private final LineMaker lineMaker;
    private final WordSearch words;
    private final Catalogue catalogue;
    private final OrderRepository orders;
    private final OrderService service;
    private final Khata khata;
    private final Replies replies;
    private final MunshiProperties properties;

    public Conversation(MessageReader reader, ProductFinder finder, LineMaker lineMaker, WordSearch words, Catalogue catalogue,
                        OrderRepository orders, OrderService service, Khata khata, Replies replies, MunshiProperties properties) {
        this.reader = reader;
        this.finder = finder;
        this.lineMaker = lineMaker;
        this.words = words;
        this.catalogue = catalogue;
        this.orders = orders;
        this.service = service;
        this.khata = khata;
        this.replies = replies;
        this.properties = properties;
    }

    public Step plan(Message message) {
        Optional<Order> open = orders.openOrder(message.customerId());
        Optional<Step> answer = open.flatMap(order -> order.firstQuestion().flatMap(q -> answerTo(order, q, message.body())));
        if (answer.isPresent()) {
            return answer.get();
        }
        ReadMessage read = reader.read(message.body());
        return switch (read.intent()) {
            case ORDER -> read.items().isEmpty() ? passOn("No items could be read") : order(message, read, open);
            case REPEAT -> repeat(message.customerId());
            case PRICE -> price(message.customerId(), read);
            case BALANCE -> () -> Outcome.reply(replies.balance(khata.balance(message.customerId())));
            case CANCEL -> cancel(open);
            case GREETING -> () -> Outcome.reply(open.isPresent() ? replies.order(open.get()) : replies.greeting(properties.shopName()));
            case OTHER -> passOn("Not an order");
        };
    }

    // ---- short answers to our own question need no model ----

    private Optional<Step> answerTo(Order order, OrderLine question, String text) {
        List<String> said = Sound.words(text);
        if (said.size() <= 4 && said.stream().anyMatch(NO::contains) && AmountParser.parse(text).isEmpty()) {
            return Optional.of(() -> after(service.answer(order.id(), question.id(), null, null)));
        }
        if (question.state() == State.HOW_MUCH) {
            Product product = catalogue.get(question.productId());
            // "2 kilo" answers the question, "2 kilo aata" is a new wish
            boolean onlyAmount = words.mentionedIn(text).stream().allMatch(p -> p.id() == product.id());
            return AmountParser.parse(text).filter(a -> onlyAmount && said.size() <= 5)
                    .map(a -> LineMaker.quantity(text, product))
                    .map(q -> () -> after(service.answer(order.id(), question.id(), product.id(), q)));
        }
        return chosen(question, text).map(product ->
                () -> after(service.answer(order.id(), question.id(), product.id(), LineMaker.quantity(question.saidAmount(), product))));
    }

    private Optional<Product> chosen(OrderLine question, String text) {
        List<Long> options = question.options();
        String bare = text.strip().replaceAll("[.)\\s]+$", "");
        if (bare.matches("\\p{Nd}")) {
            int number = Character.digit(bare.charAt(0), 10);
            return number >= 1 && number <= options.size() ? Optional.of(catalogue.get(options.get(number - 1))) : Optional.empty();
        }
        if (Sound.words(text).size() > 4) {
            return Optional.empty();
        }
        // "taaza wala", or "taaza" after we asked about "doodh"
        for (String phrase : List.of(text, text + " " + question.said())) {
            List<Product> fitting = words.certain(phrase).stream().filter(p -> options.contains(p.id())).toList();
            if (fitting.size() == 1) {
                return Optional.of(fitting.getFirst());
            }
        }
        return Optional.empty();
    }

    // ---- the intents ----

    private Step order(Message message, ReadMessage read, Optional<Order> open) {
        Set<Long> usual = orders.boughtBefore(message.customerId());
        Set<Long> inOrder = new HashSet<>();
        open.ifPresent(o -> o.lines().stream().filter(l -> l.productId() != null).forEach(l -> inOrder.add(l.productId())));
        List<NewLine> lines = new ArrayList<>();
        for (ReadMessage.Line item : read.items()) {
            // "doodh hata do" talks about the milk that is in the order, not about the one bought last month
            lines.add(lineMaker.make(item, item.action() == Action.ADD ? usual : inOrder));
        }
        List<String> missed = words.skipped(message.body(), lines.stream().map(l -> l.said() + " " + l.saidAmount()).toList())
                .stream().map(Product::name).toList();
        // The shopkeeper is told when something was probably skipped.
        return () -> {
            Outcome done = after(service.apply(message.customerId(), lines));
            return missed.isEmpty() ? done
                    : new Outcome(done.reply, "Maybe missed in this message: " + String.join(", ", missed));
        };
    }

    private Step repeat(long customerId) {
        return orders.lastConfirmed(customerId)
                .<Step>map(last -> () -> after(service.repeatLast(customerId, last)))
                .orElse(() -> Outcome.reply(replies.nothingToRepeat()));
    }

    private Step price(long customerId, ReadMessage read) {
        if (read.items().isEmpty()) {
            return passOn("A price question without a product");
        }
        Set<Product> found = new LinkedHashSet<>();
        List<String> notFound = new ArrayList<>();
        Set<Long> usual = Set.of();      // a price question should show every kind, not only the usual one
        for (ReadMessage.Line item : read.items()) {
            switch (finder.find(item.item(), usual)) {
                case Found.One one -> found.add(one.product());
                case Found.Several several -> found.addAll(several.options());
                case Found.Nothing ignored -> notFound.add(item.item());
            }
        }
        return () -> Outcome.reply(replies.price(List.copyOf(found), notFound));
    }

    private Step cancel(Optional<Order> open) {
        if (open.isEmpty()) {
            return passOn("Wants to cancel an order that is already confirmed, or there is none");
        }
        return () -> {
            service.cancel(open.get().id());
            return Outcome.reply(replies.cancelled());
        };
    }

    private Step passOn(String reason) {
        return () -> new Outcome(replies.passedOn(), reason);
    }

    private Outcome after(Order order) {
        return Outcome.reply(order.lines().isEmpty() ? replies.emptyOrder() : replies.order(order));
    }
}
