package dev.munshi.catalogue;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The shop's products. They are read far more often than they change, so a snapshot is kept in memory and replaced
 * whenever the shopkeeper changes something.
 */
@Repository
public class Catalogue {

    private final JdbcClient db;
    private volatile Map<Long, Product> products = Map.of();

    public Catalogue(JdbcClient db) {
        this.db = db;
        if (db.sql("SELECT count(*) FROM product").query(Long.class).single() == 0) {
            loadSample();
        }
        refresh();
    }

    public List<Product> all() {
        return List.copyOf(products.values());
    }

    public Product get(long id) {
        Product product = products.get(id);
        if (product == null) {
            throw new IllegalArgumentException("No product " + id);
        }
        return product;
    }

    /** Remembers that customers use this word for this product. Returns false if it was known already. */
    @Transactional
    public boolean learnWord(String word, long productId) {
        int added = db.sql("""
                INSERT INTO product_word (word, product_id, learned) VALUES (:word, :product, true)
                ON CONFLICT DO NOTHING""").param("word", word).param("product", productId).update();
        refreshAfterCommit();
        return added == 1;
    }

    @Transactional
    public void setInStock(long productId, boolean inStock) {
        db.sql("UPDATE product SET in_stock = :in WHERE id = :id").param("in", inStock).param("id", productId).update();
        refreshAfterCommit();
    }

    /** Not earlier: if the transaction is rolled back, the copy in memory must not know about it. */
    private void refreshAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refresh();
            }
        });
    }

    private void refresh() {
        Map<Long, List<String>> words = db.sql("SELECT product_id, word FROM product_word ORDER BY product_id, word")
                .query((rs, n) -> Map.entry(rs.getLong(1), rs.getString(2))).list().stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        products = db.sql("SELECT * FROM product ORDER BY id")
                .query((rs, n) -> new Product(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                        rs.getString("category"), Unit.valueOf(rs.getString("unit")), rs.getBoolean("loose"),
                        rs.getInt("pack_size"), rs.getLong("price_paise"), rs.getBoolean("in_stock"),
                        words.getOrDefault(rs.getLong("id"), List.of())))
                .list().stream()
                .collect(Collectors.toMap(Product::id, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    private void loadSample() {
        List<String> lines;
        try {
            lines = new ClassPathResource("catalogue.csv").getContentAsString(StandardCharsets.UTF_8).lines().skip(1).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (String line : lines) {
            String[] c = line.split(";");
            long id = db.sql("""
                    INSERT INTO product (sku, name, category, unit, loose, pack_size, price_paise)
                    VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                    .params(c[0], c[1], c[2], c[3], c[4].equals("yes"), Integer.parseInt(c[5]),
                            new BigDecimal(c[6]).movePointRight(2).longValueExact())
                    .query(Long.class).single();
            for (String word : c[7].split(",")) {
                db.sql("INSERT INTO product_word (word, product_id) VALUES (?, ?)").params(word.strip(), id).update();
            }
        }
    }
}
