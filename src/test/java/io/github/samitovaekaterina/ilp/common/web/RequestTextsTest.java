package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

class RequestTextsTest {

    private final JsonMapper json = JsonMapper.builder()
            .addModule(new RequestTexts().textsWithoutTheZeroCharacter())
            .build();

    record Form(String name, List<String> names) {}

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"name\": \"An\\u0000na\"}",
                "{\"name\": \"\\u0000\"}",
                "{\"name\": \"\\u0000Anna\\u0000\"}",
                "{\"names\": [\"Anna\", \"\\u0000\"]}"
            })
    void aTextWithTheZeroCharacterIsRefusedWhereverItStands(String body) {
        assertThatThrownBy(() -> json.readValue(body, Form.class)).isInstanceOf(MismatchedInputException.class);
    }

    @Test
    void otherTextsAreReadAsTheyCame() {
        assertThat(json.readValue("{\"name\": \"Anna\"}", Form.class).name()).isEqualTo("Anna");
        assertThat(json.readValue("{\"name\": \"\\u0001\\u200BAnna\"}", Form.class)
                        .name())
                .isEqualTo("\u0001\u200BAnna");
        assertThat(json.readValue("{\"name\": 12}", Form.class).name()).isEqualTo("12");
    }
}
