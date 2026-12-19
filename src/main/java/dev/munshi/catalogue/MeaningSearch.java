package dev.munshi.catalogue;

import dev.munshi.config.MunshiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Finds products by meaning: "daant wala paste" finds Colgate although no word matches.
 * <p>
 * A hundred products fit in memory, so the store is Spring AI's simple in-memory one and it is rebuilt at start.
 * With many shops, replace the {@link VectorStore} by the pgvector one; nothing else changes.
 */
@Component
public class MeaningSearch {

    private static final Logger log = LoggerFactory.getLogger(MeaningSearch.class);
    private static final Duration RETRY = Duration.ofSeconds(30);

    private final Catalogue catalogue;
    private final EmbeddingModel embeddings;
    private final MunshiProperties.Search settings;
    private volatile VectorStore store;
    private Instant lastTry = Instant.EPOCH;

    public MeaningSearch(Catalogue catalogue, EmbeddingModel embeddings, MunshiProperties properties) {
        this.catalogue = catalogue;
        this.embeddings = embeddings;
        this.settings = properties.search();
    }

    /** Never throws. If the model is away the shop still works, with word matching only. */
    public List<Product> similar(String phrase, int limit) {
        try {
            VectorStore ready = store();
            if (ready == null) {
                return List.of();
            }
            return ready.similaritySearch(SearchRequest.builder().query(settings.queryPrefix() + phrase).topK(limit).build())
                    .stream().map(d -> catalogue.get(((Number) d.getMetadata().get("product")).longValue())).toList();
        } catch (RuntimeException e) {
            log.warn("Meaning search is unavailable, using words only: {}", e.toString());
            return List.of();
        }
    }

    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        similar("doodh", 1);
    }

    private synchronized VectorStore store() {
        if (store == null && Instant.now().isAfter(lastTry.plus(RETRY))) {
            lastTry = Instant.now();
            store = build(p -> p.name() + " (" + String.join(", ", p.words()) + ")");
        }
        return store;
    }

    /** Also used by the evals, to show what happens when only the English names are indexed. */
    public VectorStore build(java.util.function.Function<Product, String> text) {
        SimpleVectorStore fresh = SimpleVectorStore.builder(embeddings).build();
        fresh.add(catalogue.all().stream()
                .map(p -> new Document(p.sku(), settings.documentPrefix() + text.apply(p), Map.of("product", p.id())))
                .toList());
        return fresh;
    }
}
