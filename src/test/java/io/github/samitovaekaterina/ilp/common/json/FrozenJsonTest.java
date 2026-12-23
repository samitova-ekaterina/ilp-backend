package io.github.samitovaekaterina.ilp.common.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FrozenJsonTest {

    @Test
    void theCopyIsEqualToTheValueAndKeepsNulls() {
        Map<String, Object> value = new HashMap<>(Map.of("text", "a", "number", 1, "share", 0.5, "yes", true));
        value.put("nothing", null);
        value.put("list", Arrays.asList("a", null, Map.of("deep", List.of(1))));

        assertThat(FrozenJson.copyOf(value)).isEqualTo(value).containsEntry("nothing", null);
        assertThat(FrozenJson.copyOf(null)).isNull();
    }

    @Test
    void aLaterChangeOfTheValueDoesNotReachTheCopyAtAnyDepth() {
        List<Object> list = new ArrayList<>(List.of("a"));
        Map<String, Object> inner = new HashMap<>(Map.of("list", list));
        Map<String, Object> value = new HashMap<>(Map.of("parts", new ArrayList<>(List.of(inner))));
        Map<String, Object> copy = FrozenJson.copyOf(value);

        list.clear();
        inner.put("added", 1);
        value.clear();

        assertThat(copy).isEqualTo(Map.of("parts", List.of(Map.of("list", List.of("a")))));
    }

    @Test
    void theCopyCannotBeChangedAtAnyDepth() {
        Map<String, Object> copy = FrozenJson.copyOf(new HashMap<>(Map.of(
                "parts", new ArrayList<>(List.of(new HashMap<>(Map.of("key", new ArrayList<>(List.of("a")))))))));
        List<?> parts = (List<?>) copy.get("parts");
        Map<?, ?> part = (Map<?, ?>) parts.getFirst();
        List<?> key = (List<?>) part.get("key");

        assertThatThrownBy(copy::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(parts::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(part::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(key::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aValueThatIsNotJsonIsRefused() {
        Map<String, Object> value = Map.of("text", new StringBuilder("a"));

        assertThatThrownBy(() -> FrozenJson.copyOf(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("java.lang.StringBuilder");
    }
}
