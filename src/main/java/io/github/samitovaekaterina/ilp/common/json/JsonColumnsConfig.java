package io.github.samitovaekaterina.ilp.common.json;

import org.hibernate.cfg.MappingSettings;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** How Hibernate reads and writes the JSON columns. */
@Configuration
public class JsonColumnsConfig {

    @Bean
    HibernatePropertiesCustomizer jsonColumns() {
        // Without it Hibernate takes Jackson 2, which another library brings, and the API works with Jackson 3.
        // A fraction is read exactly: a double would round it, and a value that broke a limit of its schema could pass.
        JsonMapper exact = JsonMapper.builder()
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .build();
        return properties -> properties.put(MappingSettings.JSON_FORMAT_MAPPER, new Jackson3JsonFormatMapper(exact));
    }
}
