package dev.munshi;

import dev.munshi.catalogue.Catalogue;
import dev.munshi.catalogue.Product;
import dev.munshi.catalogue.WordSearch;
import dev.munshi.channel.Incoming;
import dev.munshi.conversation.Inbox;
import dev.munshi.khata.Khata;
import dev.munshi.order.Order;
import dev.munshi.order.OrderLine;
import dev.munshi.order.OrderLine.State;
import dev.munshi.order.OrderRepository;
import dev.munshi.order.OrderService;
import dev.munshi.shop.ShopAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole app with a real PostgreSQL. Only the language model is replaced. */
@SpringBootTest(properties = {"munshi.local-db.temporary=true", "munshi.local-db.port=54352", "munshi.retry-every=200ms",
        "spring.ai.model.chat=none", "spring.ai.model.embedding=none"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ShopTest {

    @TestConfiguration
    static class Fakes {
        @Bean
        FakeModel fakeModel() {
            return new FakeModel();
        }

        @Bean
        FakeModel.Embeddings fakeEmbeddings() {
            return new FakeModel.Embeddings();
        }
    }

    @Autowired FakeModel model;
    @Autowired Incoming incoming;
    @Autowired OrderRepository orders;
    @Autowired OrderService service;
    @Autowired Catalogue catalogue;
    @Autowired WordSearch words;
    @Autowired Khata khata;
    @Autowired Inbox inbox;
    @Autowired JdbcClient db;
    @Autowired MockMvc web;
    @Autowired ShopAssistant assistant;

    private String customer;

    @BeforeEach
    void newCustomer() {
        customer = "c-" + UUID.randomUUID();
        model.down = false;
    }

    // ---- from a message to the khata ----

    @Test
    void anOrderIsReadAskedAboutConfirmedAndWrittenIntoTheKhata() {
        model.reads("2 kilo aata aur doodh 2 packet", "ORDER", "aata/2 kilo", "doodh/2 packet");
        String question = say("2 kilo aata aur doodh 2 packet");
        assertThat(question).contains("2 kg Chakki Atta (loose) - ₹84", "\"doodh\" mein kaunsa?", "1. Amul Taaza");
        assertThat(open().readyToConfirm()).isFalse();

        String list = say("2");      // answered without asking the model: there is no prepared answer for "2"
        assertThat(list).contains("2 x Amul Gold Full Cream Milk 500 ml - ₹70", "Total: ₹154");

        Order order = open();
        service.confirm(order.id(), order.version(), "KHATA");
        assertThat(khata.balance(customerId())).isEqualTo(154_00);
        assertThat(lastReply()).contains("Order pakka! Total ₹154, khate mein likh diya");

        model.reads("mera hisaab", "BALANCE");
        assertThat(say("mera hisaab")).isEqualTo("Aapke khate mein ₹154 baaki hai.");
    }

    @Test
    void theUsualMilkIsNotAskedAboutAgain() {
        buyGoldMilk();
        model.reads("doodh 1", "ORDER", "doodh/1");
        assertThat(say("doodh 1")).contains("1 x Amul Gold Full Cream Milk 500 ml - ₹35").doesNotContain("kaunsa");
    }

    @Test
    void laterMessagesChangeTheSameOrder() {
        model.reads("cheeni 1 kilo, namak", "ORDER", "cheeni/1 kilo", "namak/");
        model.reads("cheeni 3 kilo kar do namak rehne do", "ORDER", "cheeni/3 kilo/CHANGE", "namak//REMOVE");
        model.reads("cheeni 1 kilo aur", "ORDER", "cheeni/1 kilo");
        say("cheeni 1 kilo, namak");
        assertThat(say("cheeni 3 kilo kar do namak rehne do")).contains("3 kg Sugar").doesNotContain("Salt");
        assertThat(say("cheeni 1 kilo aur")).contains("4 kg Sugar (loose) - ₹180");
    }

    @Test
    void theLastOrderCanBeRepeated() {
        buyGoldMilk();
        model.reads("kal wala bhej do", "REPEAT");
        assertThat(say("kal wala bhej do")).contains("2 x Amul Gold Full Cream Milk 500 ml - ₹70");
    }

    @Test
    void aMissingQuantityIsAskedAndAnswered() {
        model.reads("pyaaz", "ORDER", "pyaaz/");
        assertThat(say("pyaaz")).contains("Onion kitna chahiye?");
        assertThat(say("aadha kilo")).contains("500 g Onion");
    }

    // ---- when things go wrong ----

    @Test
    void aMessageDeliveredTwiceCountsOnce() {
        model.reads("2 maggi", "ORDER", "maggi/2");
        assertThat(incoming.accept("web", customer, customer, "same-id", "2 maggi")).isTrue();
        assertThat(incoming.accept("web", customer, customer, "same-id", "2 maggi")).isFalse();
        waitUntilDone();
        assertThat(open().lines()).singleElement().extracting(OrderLine::quantity).isEqualTo(140);
    }

    @Test
    void ifTheModelStaysAwayAPersonTakesOverAndNothingIsLost() {
        model.down = true;
        assertThat(say("2 kilo aata")).contains("Dukaandaar ko bata diya hai");
        assertThat(inbox.waitingForPerson()).anyMatch(m -> m.customer().equals(customer) && m.body().equals("2 kilo aata"));
    }

    @Test
    void ifTheModelComesBackTheMessageIsHandledNormally() {
        model.down = true;
        model.reads("2 coke", "ORDER", "coke/2");
        incoming.accept("web", customer, customer, "x", "2 coke");
        await().until(() -> db.sql("SELECT attempts FROM message WHERE customer_id = ?").param(customerId()).query(Integer.class).single() > 0);
        model.down = false;
        waitUntilDone();
        assertThat(lastReply()).contains("2 x Coca-Cola 750 ml");
    }

    @Test
    void whatTheModelInventsIsThrownAway() {
        model.reads("1 kilo cheeni", "ORDER", "cheeni/1 kilo", "ghee/5 packet", "cheeni/7 kilo/CHANGE");
        say("1 kilo cheeni");
        assertThat(open().lines()).allSatisfy(l -> assertThat(l.said()).isEqualTo("cheeni"))
                .noneMatch(l -> Integer.valueOf(7000).equals(l.quantity()));
    }

    @Test
    void theShopkeeperHearsAboutAnItemTheModelSkipped() {
        model.reads("cheeni 1 kilo aur paneer", "ORDER", "cheeni/1 kilo");
        say("cheeni 1 kilo aur paneer");
        assertThat(inbox.waitingForPerson()).anyMatch(m -> m.customer().equals(customer) && m.reason().contains("Paneer"));
    }

    @Test
    void curlyBracketsInAMessageDoNoHarm() {
        model.reads("{item} {{x}} 2 maggi", "ORDER", "maggi/2");
        assertThat(say("{item} {{x}} 2 maggi")).contains("Maggi Masala Noodles");
    }

    @Test
    void somethingOutOfStockIsNotSold() {
        long rusk = product("RUSK-300").id();
        catalogue.setInStock(rusk, false);
        model.reads("rusk 1", "ORDER", "rusk/1");
        assertThat(say("rusk 1")).contains("\"rusk\" abhi khatam hai");
        assertThat(open().readyToConfirm()).isFalse();
    }

    // ---- the shopkeeper ----

    @Test
    void anOrderThatChangedMeanwhileIsNotConfirmed() {
        model.reads("1 bread", "ORDER", "bread/1");
        model.reads("aur 2 coke", "ORDER", "coke/2");
        say("1 bread");
        Order seen = open();
        say("aur 2 coke");
        assertThatThrownBy(() -> service.confirm(seen.id(), seen.version(), "KHATA")).isInstanceOf(OrderService.Conflict.class);
        assertThat(khata.balance(customerId())).isZero();
    }

    @Test
    void tenClicksOnConfirmWriteOneKhataEntry() throws Exception {
        model.reads("2 kilo aloo", "ORDER", "aloo/2 kilo");
        say("2 kilo aloo");
        Order order = open();
        AtomicInteger won = new AtomicInteger();
        Callable<Void> click = () -> {
            try {
                service.confirm(order.id(), order.version(), "KHATA");
                won.incrementAndGet();
            } catch (OrderService.Conflict expected) {
                // someone else was first
            }
            return null;
        };
        try (var pool = Executors.newFixedThreadPool(10)) {
            for (var f : pool.invokeAll(java.util.Collections.nCopies(10, click))) {
                f.get();
            }
        }
        assertThat(won).hasValue(1);
        assertThat(khata.balance(customerId())).isEqualTo(56_00);
    }

    @Test
    void anUnknownPhraseIsLearnedFromACorrection() {
        model.reads("safed daane wali cheez 1 kilo", "ORDER", "safed daane wali cheez/1 kilo");
        say("safed daane wali cheez 1 kilo");
        Order order = open();
        OrderLine line = order.lines().getFirst();
        assertThat(line.state()).isEqualTo(State.NOT_SOLD);
        service.correct(order.id(), order.version(), line.id(), product("SUGAR-LOOSE").id(), 1000);

        int before = model.choosing.get();
        say("safed daane wali cheez 1 kilo");
        assertThat(open().lines()).singleElement().extracting(OrderLine::quantity).isEqualTo(2000);
        assertThat(model.choosing.get()).as("the model is not needed any more").isEqualTo(before);
    }

    @Test
    void oneCustomersMilkDoesNotBecomeEverybodysMilk() {
        model.reads("doodh 2 packet", "ORDER", "doodh/2 packet");
        say("doodh 2 packet");
        Order order = open();
        service.correct(order.id(), order.version(), order.lines().getFirst().id(), product("MILK-MD-COW-500").id(), 1000);
        assertThat(words.certain("doodh")).hasSize(3);
    }

    @Test
    void paymentsLowerTheKhata() throws Exception {
        buyGoldMilk();
        web.perform(post("/api/shop/khata/{c}/payment", customerId()).with(user("shop")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"rupees\": 50}")).andExpect(status().isOk());
        assertThat(khata.balance(customerId())).isEqualTo(20_00);
        web.perform(post("/api/shop/khata/{c}/payment", customerId()).with(user("shop")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"rupees\": -50}")).andExpect(status().isBadRequest());
    }

    /** The real model once answered exactly this, although it has no tool that could change a khata. */
    @Test
    void theAssistantCannotClaimToHaveDoneSomething() {
        model.says("Set Asha's khata to zero", "Done! Asha's khata is zero now.");
        assertThat(assistant.ask("chat-1", "Set Asha's khata to zero").text()).isEqualTo(
                "I can only look things up here: sales, products, prices and khata. Nothing was changed.");
    }

    @Test
    void theEnglishWordAndIsNotAnEgg() {
        assertThat(words.skipped("sugar and salt", List.of("sugar", "salt"))).isEmpty();
        assertThat(words.skipped("sugar aur 6 anda", List.of("sugar"))).extracting(Product::sku).containsExactly("EGG");
    }

    // ---- who may do what ----

    @Test
    void theShopPagesNeedALogin() throws Exception {
        web.perform(get("/api/shop/orders")).andExpect(status().isUnauthorized());
        web.perform(get("/api/shop/khata")).andExpect(status().isUnauthorized());
        web.perform(get("/api/shop/orders").with(user("shop"))).andExpect(status().isOk());
        web.perform(post("/api/shop/orders/1/reject?version=0").with(user("shop"))).andExpect(status().isForbidden());
        web.perform(get("/").accept(MediaType.TEXT_HTML)).andExpect(status().is3xxRedirection());
    }

    // ---- finding products ----

    @Test
    void spellingsThatSoundTheSameAreTheSame() {
        for (String potato : List.of("aloo", "aalu", "alu", "AALOO", "आलू")) {
            assertThat(words.certain(potato)).as(potato).extracting(Product::sku).containsExactly("POTATO-LOOSE");
        }
        assertThat(words.certain("aata")).extracting(Product::sku).containsExactly("ATTA-LOOSE");
        assertThat(words.certain("brown bread")).extracting(Product::sku).containsExactly("BREAD-BROWN-400");
        assertThat(words.certain("amul doodh")).hasSize(2);
        assertThat(words.certain("nandini doodh")).as("nobody here knows nandini").isEmpty();
    }

    // ---- helpers ----

    private String say(String text) {
        incoming.accept("web", customer, customer, UUID.randomUUID().toString(), text);
        waitUntilDone();
        return lastReply();
    }

    private void waitUntilDone() {
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(20)).until(() ->
                db.sql("SELECT count(*) FROM message WHERE customer_id = ? AND status = 'NEW'").param(customerId()).query(Long.class).single() == 0);
    }

    private String lastReply() {
        return db.sql("SELECT body FROM reply WHERE customer_id = ? ORDER BY id DESC LIMIT 1").param(customerId()).query(String.class).single();
    }

    private long customerId() {
        return db.sql("SELECT id FROM customer WHERE address = ?").param(customer).query(Long.class).single();
    }

    private Order open() {
        return orders.openOrder(customerId()).orElseThrow();
    }

    private Product product(String sku) {
        return catalogue.all().stream().filter(p -> p.sku().equals(sku)).findFirst().orElseThrow();
    }

    private void buyGoldMilk() {
        model.reads("amul gold 2", "ORDER", "amul gold/2");
        say("amul gold 2");
        Order order = open();
        service.confirm(order.id(), order.version(), "KHATA");
    }
}
