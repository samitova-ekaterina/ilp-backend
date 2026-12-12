package io.github.samitovaekaterina.ilp;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** What an API description lacks: an address without a name, a description or a group, or a group by class. */
final class ApiDescriptionFaults {

    static final String NO_SUMMARY = "no summary";
    static final String NO_DESCRIPTION = "no description";
    static final String NO_GROUP = "no group";
    static final String GROUP_NAMED_AFTER_A_CLASS = "group named after a class";

    // A path holds its operations under these keys; other keys, such as "parameters", are not operations.
    private static final Set<String> METHODS =
            Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

    // The ending of a group named after a class, such as "user-controller" of springdoc or "UserController".
    private static final String CLASS_ENDING = "controller";

    // Only the letters of a group count: "user-controller", "UserController" and "User Controller" are one name.
    private static final Pattern NOT_A_LETTER = Pattern.compile("[^\\p{L}]");

    private ApiDescriptionFaults() {}

    // One line for every fault, such as "GET /api/v1/countries: no summary"; empty when nothing is missing.
    static List<String> faultsOf(JsonNode description) {
        List<String> faults = new ArrayList<>();
        for (Map.Entry<String, JsonNode> path : description.path("paths").properties()) {
            for (Map.Entry<String, JsonNode> entry : path.getValue().properties()) {
                if (METHODS.contains(entry.getKey())) {
                    String address = entry.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey();
                    faults.addAll(faultsOfTheOperation(address, entry.getValue()));
                }
            }
        }
        return faults;
    }

    private static List<String> faultsOfTheOperation(String address, JsonNode operation) {
        List<String> faults = new ArrayList<>();
        if (isBlank(operation.path("summary"))) {
            faults.add(address + ": " + NO_SUMMARY);
        }
        if (isBlank(operation.path("description"))) {
            faults.add(address + ": " + NO_DESCRIPTION);
        }
        List<String> groups = new ArrayList<>();
        for (JsonNode group : operation.path("tags")) {
            if (!isBlank(group)) {
                groups.add(group.asText());
            }
        }
        if (groups.isEmpty()) {
            faults.add(address + ": " + NO_GROUP);
        }
        if (groups.stream().anyMatch(ApiDescriptionFaults::isNamedAfterAClass)) {
            faults.add(address + ": " + GROUP_NAMED_AFTER_A_CLASS);
        }
        return faults;
    }

    private static boolean isNamedAfterAClass(String group) {
        return NOT_A_LETTER
                .matcher(group.toLowerCase(Locale.ROOT))
                .replaceAll("")
                .endsWith(CLASS_ENDING);
    }

    // A missing field, an empty text and a text of spaces all mean that there is no text.
    private static boolean isBlank(JsonNode text) {
        return !text.isTextual() || text.asText().isBlank();
    }
}
