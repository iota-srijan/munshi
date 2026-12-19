package dev.munshi.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Everything about the shop that can be changed without touching code. */
@ConfigurationProperties("munshi")
public record MunshiProperties(@DefaultValue("Apni Dukaan") String shopName, String password,
                               @DefaultValue Search search, @DefaultValue Telegram telegram) {

    /**
     * @param queryPrefix    embedding models are trained with a fixed opening phrase; without it embeddinggemma is far worse
     * @param documentPrefix the same for the products
     */
    public record Search(@DefaultValue("8") int candidates, @DefaultValue("") String queryPrefix,
                         @DefaultValue("") String documentPrefix) {
    }

    public record Telegram(@DefaultValue("") String token, @DefaultValue("https://api.telegram.org") String url) {
        public boolean enabled() {
            return !token.isBlank();
        }
    }
}
