package dev.munshi.reading;

import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaOrderTest {

    /**
     * The model writes fields in the order of the schema. When it had to give the amount before it had named the item,
     * it stopped copying and started to translate, so this order is part of the prompt and not a detail.
     */
    @Test
    void theModelNamesTheItemBeforeTheAmount() {
        String schema = new BeanOutputConverter<>(ReadMessage.class).getJsonSchema();
        assertThat(schema.indexOf("\"item\"")).isPositive()
                .isLessThan(schema.indexOf("\"amount\""));
        assertThat(schema.indexOf("\"amount\"")).isLessThan(schema.indexOf("\"action\""));
    }
}
