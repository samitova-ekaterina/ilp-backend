package io.github.samitovaekaterina.ilp.common.json;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.cfg.MappingSettings;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;

class JsonColumnsConfigTest {

    @Test
    void aFractionGoesThroughAColumnWithoutRounding() {
        Map<String, Object> value = FrozenJson.copyOf(Map.of(
                "below", new BigDecimal("0.99999999999999999"),
                "above", new BigDecimal("1.00000000000000001"),
                "list", List.of(0.1, 5L, Long.MAX_VALUE)));
        var type = new TypeReference<Map<String, Object>>() {}.getType();
        Jackson3JsonFormatMapper mapper = mapper();

        Map<String, Object> read = mapper.fromString(mapper.toString(value, type), type);

        // Equal with the classes of the numbers too, so Hibernate does not take a value just saved for a changed one.
        assertThat(read).isEqualTo(value);
    }

    private static Jackson3JsonFormatMapper mapper() {
        Map<String, Object> properties = new HashMap<>();
        new JsonColumnsConfig().jsonColumns().customize(properties);
        return (Jackson3JsonFormatMapper) properties.get(MappingSettings.JSON_FORMAT_MAPPER);
    }
}
