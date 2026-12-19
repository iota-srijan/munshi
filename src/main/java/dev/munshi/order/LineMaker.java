package dev.munshi.order;

import dev.munshi.amount.AmountParser;
import dev.munshi.amount.Quantity;
import dev.munshi.catalogue.Product;
import dev.munshi.order.OrderLine.State;
import dev.munshi.reading.ProductFinder;
import dev.munshi.reading.ProductFinder.Found;
import dev.munshi.reading.ReadMessage.Line;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** Turns "aata, 2 kilo" into an order line, or into the question that has to be asked. */
@Component
public class LineMaker {

    private final ProductFinder finder;

    public LineMaker(ProductFinder finder) {
        this.finder = finder;
    }

    public NewLine make(Line line, Set<Long> preferred) {
        return switch (finder.find(line.item(), preferred)) {
            case Found.Nothing ignored -> new NewLine(line.action(), line.item(), line.amount(), State.NOT_SOLD, null, null,
                    List.of(), null);
            case Found.Several several -> new NewLine(line.action(), line.item(), line.amount(), State.WHICH, null, null,
                    several.options().stream().map(Product::id).toList(), null);
            case Found.One one -> withProduct(line, one.product());
        };
    }

    static NewLine withProduct(Line line, Product product) {
        if (!product.inStock()) {
            return new NewLine(line.action(), line.item(), line.amount(), State.NOT_SOLD, product.id(), null, List.of(), "out of stock");
        }
        Result result = quantity(line.amount(), product);
        return new NewLine(line.action(), line.item(), line.amount(), result.units == null ? State.HOW_MUCH : State.OK,
                product.id(), result.units, List.of(), result.note);
    }

    /** @param units null when the customer has to be asked, {@code note} then says why */
    public record Result(Integer units, String note) {
    }

    /** No amount said: one packet is a safe guess that the customer sees in the reply. For loose goods there is no safe guess. */
    public static Result quantity(String amount, Product product) {
        if (amount.isBlank()) {
            return product.loose() ? new Result(null, null) : new Result(product.packSize(), null);
        }
        return AmountParser.parse(amount)
                .map(a -> switch (Quantity.of(a, product)) {
                    case Quantity.Known known -> new Result(known.units(), known.warning());
                    case Quantity.Ask ask -> new Result(null, ask.why());
                })
                .orElse(new Result(null, null));
    }
}
