package dev.munshi.conversation;

import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.Product;
import dev.munshi.order.Order;
import dev.munshi.order.OrderLine;
import dev.munshi.order.OrderLine.State;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Every sentence a customer can receive. These are fixed sentences with values filled in, not text from the model:
 * a price in a reply is always the price in the database.
 */
@Component
public class Replies {

    private final Catalogue catalogue;

    public Replies(Catalogue catalogue) {
        this.catalogue = catalogue;
    }

    public String order(Order order) {
        StringBuilder text = new StringBuilder();
        List<OrderLine> known = order.lines().stream().filter(l -> l.state() == State.OK).toList();
        if (!known.isEmpty()) {
            text.append("Likh liya:\n");
            for (OrderLine line : known) {
                Product p = catalogue.get(line.productId());
                text.append("• ").append(Say.amount(p, line.quantity())).append(" ").append(p.name())
                        .append(" - ").append(Say.rupees(line.pricePaise())).append("\n");
            }
            text.append("Total: ").append(Say.rupees(order.totalPaise())).append("\n");
        }
        for (OrderLine line : order.lines()) {
            if (line.state() == State.NOT_SOLD) {
                text.append("\"").append(line.said()).append("\" ")
                        .append("out of stock".equals(line.warning()) ? "abhi khatam hai." : "humare paas nahi mila.").append("\n");
            }
        }
        order.firstQuestion().ifPresentOrElse(q -> text.append("\n").append(question(q)),
                () -> text.append(known.isEmpty() ? "Kuch aur chahiye to likhiye." : "Dukaandaar dekh kar pakka karenge."));
        return text.toString().strip();
    }

    public String question(OrderLine line) {
        if (line.state() == State.WHICH) {
            StringBuilder text = new StringBuilder("\"").append(line.said()).append("\" mein kaunsa?\n");
            for (int i = 0; i < line.options().size(); i++) {
                Product p = catalogue.get(line.options().get(i));
                text.append(i + 1).append(". ").append(p.name()).append(" - ").append(Say.price(p)).append("\n");
            }
            return text.append("Number bhej dijiye.").toString();
        }
        Product p = catalogue.get(line.productId());
        return p.name() + " kitna chahiye?" + (line.warning() == null ? "" : " (" + line.warning() + ")");
    }

    public String emptyOrder() {
        return "Theek hai, hata diya. Ab list khaali hai.";
    }

    public String price(List<Product> products, List<String> notFound) {
        StringBuilder text = new StringBuilder();
        for (Product p : products) {
            text.append(p.name()).append(" - ").append(p.inStock() ? Say.price(p) : "abhi khatam hai").append("\n");
        }
        notFound.forEach(item -> text.append("\"").append(item).append("\" humare paas nahi mila.\n"));
        return text.append("Chahiye to matra likh dijiye.").toString();
    }

    public String balance(long paise) {
        return paise > 0 ? "Aapke khate mein " + Say.rupees(paise) + " baaki hai."
                : paise < 0 ? "Aapke " + Say.rupees(-paise) + " humare paas jama hain." : "Aapka khata saaf hai.";
    }

    public String confirmed(Order order, String payBy) {
        return "Order pakka! Total " + Say.rupees(order.totalPaise())
                + (payBy.equals("KHATA") ? ", khate mein likh diya." : ", cash / UPI dena hai.");
    }

    public String rejected() {
        return "Maaf kijiye, yeh order nahi ho payega. Dukaan par baat kar lijiye.";
    }

    public String cancelled() {
        return "Theek hai, order cancel kar diya.";
    }

    public String nothingToRepeat() {
        return "Aapka koi purana order nahi mila. Saaman likh dijiye.";
    }

    public String greeting(String shop) {
        return "Namaste! " + shop + " mein swagat hai. Jo saaman chahiye likh dijiye.";
    }

    public String passedOn() {
        return "Dukaandaar ko bata diya hai, woh khud jawab denge.";
    }
}
