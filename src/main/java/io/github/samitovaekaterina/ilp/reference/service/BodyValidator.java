package io.github.samitovaekaterina.ilp.reference.service;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaException;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks the JSON values of exercises, tasks and answers against a schema; no other class calls the library for it. */
@Component
public class BodyValidator {

    // A body with hundreds of wrong parts must not fill the log.
    private static final int FAULTS_IN_THE_MESSAGE = 5;

    private final JsonMapper json = JsonMapper.shared();

    // The library compares an integer with a limit of the size of long as a long, and a number outside that range is a
    // failure there. A limit read as BigInteger is compared exactly.
    private final JsonMapper schemas = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    // A schema is data of the catalogue, so an address in it must never make the server load anything.
    private final SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            settings -> settings.schemaLoader(loader -> loader.block(address -> true)));

    // Reading a schema costs more than checking a value, and the catalogue changes only with a new version.
    private final Map<Map<String, Object>, Schema> parsedSchemas = new ConcurrentHashMap<>();

    /**
     * Checks a value against one section of a schema. Refuses a value that does not fit the section or cannot be saved
     * as JSON. Refuses any value when the schema has no such section. A schema that cannot be used is a fault of the
     * catalogue, not of the value.
     */
    public void check(Map<String, Object> schema, BodySection section, Map<String, Object> value) {
        Map<String, Object> checked = asItIsSaved(value);
        List<Error> faults;
        try {
            faults = findFaults(schema, section, checked);
        } catch (SchemaException | IllegalArgumentException e) {
            throw new IllegalStateException("The schema cannot be used", e);
        }
        if (!faults.isEmpty()) {
            throw new InvalidBodyException(
                    "The value does not fit the schema. Faults: " + faults.size() + ", first: " + describe(faults));
        }
    }

    // The table classes keep the same copy, so a value they would refuse is refused here.
    private static Map<String, Object> asItIsSaved(Map<String, Object> value) {
        try {
            return FrozenJson.copyOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidBodyException("The value cannot be saved as JSON", e);
        }
    }

    private List<Error> findFaults(Map<String, Object> schema, BodySection section, Map<String, Object> value) {
        // The key is a copy: a caller who changes a schema later must not change the key of the one already read.
        Schema parsed = parsedSchemas.computeIfAbsent(FrozenJson.copyOf(schema), this::parse);
        if (!parsed.getSchemaNode().path("properties").has(section.getWord())) {
            throw new InvalidBodyException("The schema has no section " + section.getWord());
        }
        // The schema describes the sections as parts of one object, so the value is put in its place there.
        return parsed.validate(json.valueToTree(Collections.singletonMap(section.getWord(), value)));
    }

    private Schema parse(Map<String, Object> schema) {
        JsonNode tree = schemas.readTree(schemas.writeValueAsString(schema));
        return registry.getSchema(tree);
    }

    // Only places and names of rules: the text of a library message may repeat the value itself.
    private static String describe(List<Error> faults) {
        return faults.stream()
                .limit(FAULTS_IN_THE_MESSAGE)
                .map(fault -> fault.getInstanceLocation() + " " + fault.getKeyword())
                .collect(Collectors.joining(", "));
    }
}
