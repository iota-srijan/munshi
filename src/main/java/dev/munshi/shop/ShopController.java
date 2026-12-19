package dev.munshi.shop;

import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.Product;
import dev.munshi.conversation.Inbox;
import dev.munshi.conversation.Outbox;
import dev.munshi.conversation.Say;
import dev.munshi.khata.Khata;
import dev.munshi.order.Order;
import dev.munshi.order.OrderLine;
import dev.munshi.order.OrderRepository;
import dev.munshi.order.OrderService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/** What the shopkeeper's page uses. Every address here needs the shopkeeper's login. */
@RestController
@RequestMapping("/api/shop")
public class ShopController {

    public record LineView(long id, String said, String saidAmount, OrderLine.State state, Long productId, String product,
                           Integer quantity, String amount, String price, String warning, List<String> options) {
    }

    public record OrderView(long id, String customer, Order.Status status, int version, String total, String payBy,
                            boolean ready, List<LineView> lines) {
    }

    public record ProductView(long id, String name, String price, boolean loose, int packSize, String unit, boolean inStock) {
    }

    public record KhataView(long customerId, String customer, String balance, boolean owes) {
    }

    public enum PayBy { CASH, KHATA }

    public record Confirm(int version, PayBy payBy) {
    }

    public record Correction(int version, long productId, int quantity) {
    }

    public record Payment(BigDecimal rupees) {
    }

    public record Text(String text) {
    }

    private final OrderRepository orders;
    private final OrderService service;
    private final Catalogue catalogue;
    private final Khata khata;
    private final Inbox inbox;
    private final Outbox outbox;

    public ShopController(OrderRepository orders, OrderService service, Catalogue catalogue, Khata khata, Inbox inbox, Outbox outbox) {
        this.orders = orders;
        this.service = service;
        this.catalogue = catalogue;
        this.khata = khata;
        this.inbox = inbox;
        this.outbox = outbox;
    }

    @GetMapping("/orders")
    public List<OrderView> orders(@RequestParam(defaultValue = "OPEN") Order.Status status) {
        return orders.latest(status, 50).stream().map(this::view).toList();
    }

    @PostMapping("/orders/{id}/confirm")
    public OrderView confirm(@PathVariable long id, @RequestBody Confirm body) {
        if (body.payBy() == null) {
            throw new IllegalArgumentException("Choose cash or khata");
        }
        return view(service.confirm(id, body.version(), body.payBy().name()));
    }

    @PostMapping("/orders/{id}/reject")
    public void reject(@PathVariable long id, @RequestParam int version) {
        service.reject(id, version);
    }

    @PutMapping("/orders/{id}/lines/{line}")
    public OrderView correct(@PathVariable long id, @PathVariable long line, @RequestBody Correction body) {
        return view(service.correct(id, body.version(), line, body.productId(), body.quantity()));
    }

    @DeleteMapping("/orders/{id}/lines/{line}")
    public OrderView remove(@PathVariable long id, @PathVariable long line, @RequestParam int version) {
        return view(service.removeLine(id, version, line));
    }

    @GetMapping("/products")
    public List<ProductView> products() {
        return catalogue.all().stream().map(p -> new ProductView(p.id(), p.name(), Say.price(p), p.loose(), p.packSize(),
                p.unit().name(), p.inStock())).toList();
    }

    @PostMapping("/products/{id}/stock")
    public void stock(@PathVariable long id, @RequestParam boolean in) {
        catalogue.setInStock(id, in);
    }

    @GetMapping("/attention")
    public List<Inbox.Waiting> attention() {
        return inbox.waitingForPerson();
    }

    /** An empty text only ticks the message off. */
    @PostMapping("/attention/{message}")
    @Transactional
    public void handle(@PathVariable long message, @RequestBody Text body) {
        long customer = inbox.handled(message).orElseThrow(() -> new OrderService.Conflict("Already handled"));
        if (body.text() != null && !body.text().isBlank()) {
            outbox.send(customer, message, body.text().strip());
        }
    }

    @GetMapping("/khata")
    public List<KhataView> khata() {
        return khata.balances().stream()
                .map(b -> new KhataView(b.customerId(), b.customer(), Say.rupees(b.paise()), b.paise() > 0)).toList();
    }

    @PostMapping("/khata/{customer}/payment")
    public void payment(@PathVariable long customer, @RequestBody Payment body) {
        if (body.rupees() == null) {
            throw new IllegalArgumentException("Write an amount in rupees");
        }
        khata.addPayment(customer, body.rupees().movePointRight(2).longValueExact());
    }

    private OrderView view(Order o) {
        return new OrderView(o.id(), o.customer(), o.status(), o.version(), Say.rupees(o.totalPaise()), o.payBy(), o.readyToConfirm(),
                o.lines().stream().map(this::view).toList());
    }

    private LineView view(OrderLine l) {
        Product p = l.productId() == null ? null : catalogue.get(l.productId());
        return new LineView(l.id(), l.said(), l.saidAmount(), l.state(), l.productId(), p == null ? null : p.name(), l.quantity(),
                p == null || l.quantity() == null ? null : Say.amount(p, l.quantity()), Say.rupees(l.pricePaise()), l.warning(),
                l.options().stream().map(id -> catalogue.get(id).name()).toList());
    }
}
