package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

class RequestValuesTest {

    private final JsonMapper json = mapper();

    record Form(String text, List<String> texts, Boolean agreed, Integer year) {}

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"text\": 1}",
                "{\"text\": 1.5}",
                "{\"text\": true}",
                "{\"texts\": [\"a\", 2]}",
                "{\"texts\": [false]}",
                "{\"agreed\": 2}",
                "{\"agreed\": 0}",
                "{\"agreed\": 1.5}",
                "{\"agreed\": \"true\"}",
                "{\"agreed\": \"\"}",
                "{\"year\": \"2010\"}",
                "{\"year\": \"\"}",
                "{\"year\": 2010.5}",
                "{\"year\": true}"
            })
    void aValueOfAnotherKindIsRefused(String body) {
        assertThatThrownBy(() -> json.readValue(body, Form.class)).isInstanceOf(MismatchedInputException.class);
    }

    @Test
    void valuesOfTheirOwnKindAndMissingOnesAreReadAsTheyCame() {
        assertThat(json.readValue(
                        "{\"text\": \"\", \"texts\": [\"1\", null], \"agreed\": false, \"year\": 2010}", Form.class))
                .isEqualTo(new Form("", Arrays.asList("1", null), false, 2010));
        assertThat(json.readValue("{\"text\": null, \"agreed\": null, \"year\": null}", Form.class))
                .isEqualTo(new Form(null, null, null, null));
    }

    // With the reader of texts beside it, as the application has them.
    private static JsonMapper mapper() {
        JsonMapper.Builder builder = JsonMapper.builder().addModule(new RequestTexts().textsWithoutTheZeroCharacter());
        new RequestValues().valuesOfTheirOwnKind().customize(builder);
        return builder.build();
    }
}
