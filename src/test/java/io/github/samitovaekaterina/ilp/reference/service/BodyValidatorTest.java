package io.github.samitovaekaterina.ilp.reference.service;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class BodyValidatorTest {

    // The schema of the type mark_in_text: the learner answers with the places marked in the text.
    private static final Map<String, Object> MARK_IN_TEXT = json("""
            {"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object", "properties": {
              "body": {"type": "object", "required": ["parts"], "properties": {
                "parts": {"type": "array", "minItems": 1, "items": {
                  "type": "object", "required": ["id", "key", "isExample"], "properties": {
                    "id": {"type": "string"},
                    "key": {"type": "array", "minItems": 1, "items": %1$s},
                    "isExample": {"type": "boolean"}}}}}},
              "answer_content": {"type": "object", "required": ["parts"], "properties": {
                "parts": {"type": "array", "items": {
                  "type": "object", "required": ["id", "marked"], "properties": {
                    "id": {"type": "string"},
                    "marked": {"type": "array", "items": %1$s}}}}}}}}
            """.formatted("""
            {"type": "object", "required": ["position", "length"], "properties": {
              "position": {"type": "integer", "minimum": 0},
              "length": {"type": "integer", "minimum": 1}}}"""));

    @RegisterExtension
    static final WireMockExtension outside = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private final BodyValidator validator = new BodyValidator();

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            ANSWER_CONTENT | {"parts": [{"id": "p1", "marked": [{"position": 4, "length": 5}]}]}
            ANSWER_CONTENT | {"parts": [{"id": "p1", "marked": []}]}
            BODY           | {"parts": [{"id": "p1", "key": [{"position": 0, "length": 1}], "isExample": false}]}
            """)
    void aValueThatFitsItsSectionIsAccepted(BodySection section, String value) {
        Map<String, Object> right = json(value);

        assertThatCode(() -> validator.check(MARK_IN_TEXT, section, right)).doesNotThrowAnyException();
    }

    // Every value has one fault, and the message names its place and the broken rule.
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            ANSWER_CONTENT | {"parts": [{"id": "p1", "marked": {}}]}                  | /answer_content/parts/0/marked type
            ANSWER_CONTENT | {}                                                       | /answer_content required
            BODY           | {"parts": [{"id": "p1", "key": {}, "isExample": false}]} | /body/parts/0/key type
            BODY           | {"parts": [{"id": "p1", "key": [], "isExample": false}]} | /body/parts/0/key minItems
            BODY           | {}                                                       | /body required
            """)
    void aValueWithAFaultIsRefused(BodySection section, String value, String fault) {
        Map<String, Object> wrong = json(value);

        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, section, wrong))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessage("The value does not fit the schema. Faults: 1, first: " + fault);
    }

    @Test
    void anAnswerIsNotTakenForABody() {
        Map<String, Object> answer = json("""
                {"parts": [{"id": "p1", "marked": []}]}""");

        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, BodySection.BODY, answer))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body/parts/0 required");
    }

    @Test
    void aValueOfASectionTheSchemaDoesNotHaveIsRefused() {
        Map<String, Object> bank = Map.of();

        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, BodySection.SHARED_BODY, bank))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessage("The schema has no section shared_body");
    }

    @ParameterizedTest
    @EnumSource(names = {"BODY", "ANSWER_CONTENT"})
    void noValueAtAllIsRefused(BodySection section) {
        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, section, null))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/" + section.getWord() + " type");
    }

    @Test
    void theMessageCountsAllFaultsNamesTheFirstFiveAndRepeatsNoValue() {
        String part = """
                {"id": "p1", "marked": "the text of a learner"}""";
        Map<String, Object> wrong = json("{\"parts\": [" + (part + ",").repeat(6) + part + "]}");

        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, BodySection.ANSWER_CONTENT, wrong))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("Faults: 7")
                .hasMessageContaining("/answer_content/parts/4/marked type")
                .hasMessageNotContaining("/answer_content/parts/5")
                .hasMessageNotContaining("learner");
    }

    @Test
    void aSchemaMayReferToItsOwnPart() {
        Map<String, Object> schema = json("""
                {"$defs": {"place": {"type": "integer"}}, "properties": {"body": {"$ref": "#/$defs/place"}}}""");
        Map<String, Object> value = Map.of();

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body type");
    }

    @Test
    void anAddressOutsideTheSchemaIsNeverOpened() {
        // The answer would fit any value, so a check that opened the address would pass.
        outside.stubFor(get(anyUrl()).willReturn(okJson("{}")));

        assertAddressIsNotOpened(outside.baseUrl() + "/schema.json");

        outside.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void aFileInsideTheApplicationIsNotOpenedEither() {
        // The library carries this file with it and would find it.
        assertAddressIsNotOpened("classpath:/draft/2020-12/schema");
    }

    @Test
    void eachSchemaIsReadOnceAndKeptApartFromTheOthers() {
        Map<String, Object> free = json("""
                {"properties": {"body": {"type": "object"}}}""");
        Map<String, Object> empty = Map.of();
        validator.check(free, BodySection.BODY, empty);
        Object read = parsedSchemas().get(free);

        validator.check(json("""
                {"properties": {"body": {"type": "object"}}}"""), BodySection.BODY, empty);
        assertThatThrownBy(() -> validator.check(MARK_IN_TEXT, BodySection.BODY, empty))
                .isInstanceOf(InvalidBodyException.class);

        assertThat(parsedSchemas()).hasSize(2);
        assertThat(parsedSchemas().get(free)).isNotNull().isSameAs(read);
    }

    @Test
    void aSchemaChangedByTheCallerIsReadAnew() {
        Map<String, Object> limits = new HashMap<>(Map.of("type", "array", "minItems", 2, "maxItems", 5));
        Map<String, Object> schema = schemaOfParts(limits);
        Map<String, Object> value = Map.of("parts", List.of("a", "b"));
        int before = schema.hashCode();
        validator.check(schema, BodySection.BODY, value);

        limits.putAll(Map.of("minItems", 3, "maxItems", 4));

        // The hash is the same on purpose: with another one the old entry would not be found anyway.
        assertThat(schema.hashCode()).isEqualTo(before);
        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body/parts minItems");
        validator.check(schemaOfParts(Map.of("type", "array", "minItems", 2, "maxItems", 5)), BodySection.BODY, value);
        assertThat(parsedSchemas()).hasSize(2);
    }

    @Test
    void aFractionIsComparedWithALimitWithoutRounding() {
        Map<String, Object> schema = schemaOfParts(Map.of("maximum", 1));

        validator.check(schema, BodySection.BODY, Map.of("parts", new BigDecimal("0.99999999999999999")));

        Map<String, Object> above = Map.of("parts", new BigDecimal("1.00000000000000001"));
        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, above))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body/parts maximum");
    }

    @Test
    void aFractionInTheSchemaIsReadWithoutRounding() {
        Map<String, Object> schema = schemaOfParts(Map.of("maximum", new BigDecimal("0.99999999999999999")));
        Map<String, Object> value = Map.of("parts", 1);

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body/parts maximum");
    }

    @Test
    void aSchemaWithANumberThatCanBeChangedIsRefused() {
        Map<String, Object> schema = schemaOfParts(Map.of("minItems", new AtomicInteger(1)));
        Map<String, Object> value = Map.of("parts", List.of("a"));

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The schema cannot be used")
                .hasStackTraceContaining("AtomicInteger");
    }

    @ParameterizedTest
    @CsvSource({
        "minimum, 9223372036854775807",
        "minimum, 9223372036854775808",
        "minimum, 9223372036854775808.0",
        "maximum, -9223372036854775809",
        "maximum, -9223372036854775809.0",
        "exclusiveMinimum, 9223372036854775808.0",
        "exclusiveMaximum, -9223372036854775809.0"
    })
    void anIntegerOutsideTheRangeOfLongIsComparedWithALimit(String limit, BigDecimal number) {
        Map<String, Object> schema = schemaOfParts(Map.of("type", "integer", limit, 1));
        Map<String, Object> value = Map.of("parts", number);

        assertThatCode(() -> validator.check(schema, BodySection.BODY, value)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
        "minimum, -9223372036854775809",
        "minimum, -9223372036854775809.0",
        "minimum, -9223372036854775809.5",
        "maximum, 9223372036854775808.0",
        "maximum, 9223372036854775808.5",
        "exclusiveMinimum, -9223372036854775809.5",
        "exclusiveMaximum, 9223372036854775808.5"
    })
    void aNumberOutsideTheRangeOfLongAndPastALimitIsRefused(String limit, BigDecimal number) {
        Map<String, Object> schema = schemaOfParts(Map.of("type", "integer", limit, 1));
        Map<String, Object> value = Map.of("parts", number);

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessageContaining("/body/parts " + limit)
                .hasMessageNotContaining("9223372036854775");
    }

    @Test
    void aFractionOutsideTheRangeOfLongIsNoIntegerThoughItKeepsTheLimit() {
        Map<String, Object> schema = schemaOfParts(Map.of("type", "integer", "minimum", 1));
        Map<String, Object> value = Map.of("parts", new BigDecimal("9223372036854775808.5"));

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessage("The value does not fit the schema. Faults: 1, first: /body/parts type");
    }

    @Test
    void aValueThatATableClassWouldRefuseIsRefusedWithoutTheValueInTheWords() {
        Map<String, Object> schema = schemaOfParts(Map.of("type", "integer"));
        Map<String, Object> value = Map.of("parts", new BigDecimal("7E+1000"));

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(InvalidBodyException.class)
                .hasMessage("The value cannot be saved as JSON")
                .hasRootCauseMessage("Not a number that can be read back: over 1000 digits");
    }

    private static Map<String, Object> schemaOfParts(Map<String, Object> limits) {
        return Map.of("properties", Map.of("body", Map.of("properties", Map.of("parts", limits))));
    }

    private void assertAddressIsNotOpened(String address) {
        Map<String, Object> schema = Map.of("properties", Map.of("body", Map.of("$ref", address)));
        Map<String, Object> value = Map.of();

        assertThatThrownBy(() -> validator.check(schema, BodySection.BODY, value))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The schema cannot be used")
                .hasStackTraceContaining(address)
                .hasStackTraceContaining("not allowed to be loaded");
    }

    private Map<?, ?> parsedSchemas() {
        return (Map<?, ?>) ReflectionTestUtils.getField(validator, "parsedSchemas");
    }

    private static Map<String, Object> json(String text) {
        return JsonMapper.shared().readValue(text, new TypeReference<>() {});
    }
}
