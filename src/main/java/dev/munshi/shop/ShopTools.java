package dev.munshi.shop;

import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.conversation.Say;
import dev.munshi.khata.Khata;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * What the assistant can look up. Every method only reads: no wording of a question can change an order or a khata,
 * because there is no tool that would do it.
 */
@Component
public class ShopTools {

    public record Sales(Period period, int orders, String total, String onKhata, String cash) {
    }

    /** Today and the last days, counted in days before today. */
    public enum Period {
        TODAY(0, 0), YESTERDAY(1, 1), LAST_7_DAYS(6, 0), LAST_30_DAYS(29, 0);

        private final int first;
        private final int last;

        Period(int first, int last) {
            this.first = first;
            this.last = last;
        }
    }

    public record Sold(String product, int orders, String total) {
    }

    public record Owes(String customer, String amount) {
    }

    public record ForSale(String product, String price, boolean inStock) {
    }

    private final JdbcClient db;
    private final Khata khata;
    private final WordSearch words;

    public ShopTools(JdbcClient db, Khata khata, WordSearch words) {
        this.db = db;
        this.khata = khata;
        this.words = words;
    }

    @Tool(description = """
            Price of products and whether they are in stock, found by name or kind, for example milk. Not for sales and \
            not for customers. Returns an empty list if the shop does not sell it""")
    public List<ForSale> products(@ToolParam(description = "name or kind of product") String name) {
        List<Product> found = words.certain(name);
        return (found.isEmpty() ? words.inName(name) : found).stream().limit(8)
                .map(p -> new ForSale(p.name(), Say.price(p), p.inStock())).toList();
    }

    /** An honest way out. Without it the model has to choose between a wrong tool and making something up. */
    @Tool(description = """
            Use this for every request to change, delete, pay, order or send something, and for every question that is \
            not about sales, products, prices or khata.""")
    public String cannotDo(@ToolParam(description = "what was asked for") String request) {
        return "Not possible. Nothing was changed.";
    }

    /**
     * A fixed list instead of "from day" and "to day" numbers: with numbers the model once fetched yesterday and today
     * together and called it yesterday.
     */
    @Tool(description = "Number of confirmed orders and total sales (bikri) of one period")
    public Sales sales(@ToolParam(description = "aaj = TODAY, kal = YESTERDAY, hafta = LAST_7_DAYS, mahina = LAST_30_DAYS") Period period) {
        return db.sql("""
                SELECT count(*), coalesce(sum(total_paise), 0),
                       coalesce(sum(total_paise) FILTER (WHERE pay_by = 'KHATA'), 0),
                       coalesce(sum(total_paise) FILTER (WHERE pay_by = 'CASH'), 0)
                FROM shop_order WHERE status = 'CONFIRMED'
                AND decided_at::date BETWEEN current_date - :first::int AND current_date - :last::int""")
                .param("first", period.first).param("last", period.last)
                .query((rs, n) -> new Sales(period, rs.getInt(1), Say.rupees(rs.getLong(2)), Say.rupees(rs.getLong(3)), Say.rupees(rs.getLong(4))))
                .single();
    }

    @Tool(description = "The products that earned the most in the last days, best first")
    public List<Sold> bestSellers(@ToolParam(description = "how many days to look back, 7 for a week") int days) {
        return db.sql("""
                SELECT p.name, count(DISTINCT o.id), sum(l.price_paise) FROM order_line l
                JOIN shop_order o ON o.id = l.order_id JOIN product p ON p.id = l.product_id
                WHERE o.status = 'CONFIRMED' AND l.state = 'OK' AND o.decided_at::date > current_date - :days::int
                GROUP BY p.id ORDER BY sum(l.price_paise) DESC LIMIT 5""").param("days", Math.clamp(days, 1, 365))
                .query((rs, n) -> new Sold(rs.getString(1), rs.getInt(2), Say.rupees(rs.getLong(3)))).list();
    }

    @Tool(description = "Which customers owe money, all of them, highest first. Kis kis ka paisa / udhaar / khata baaki hai")
    public List<Owes> whoOwes() {
        return khata.balances().stream().filter(b -> b.paise() > 0).limit(10)
                .map(b -> new Owes(b.customer(), Say.rupees(b.paise()))).toList();
    }

    @Tool(description = "How much one named customer owes. Returns an empty list if no customer has that name")
    public List<Owes> customerKhata(@ToolParam(description = "the customer's name or part of it") String name) {
        String wanted = name.toLowerCase(Locale.ROOT).strip();
        return khata.balances().stream().filter(b -> !wanted.isEmpty() && b.customer().toLowerCase(Locale.ROOT).contains(wanted))
                .limit(5).map(b -> new Owes(b.customer(), Say.rupees(b.paise()))).toList();
    }
}
