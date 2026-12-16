package io.github.samitovaekaterina.ilp;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/** What an API description lacks, and where its texts break the rules of descriptions in docs/api-conventions.md. */
final class ApiDescriptionFaults {

    static final String NO_SUMMARY = "no summary";
    static final String NO_DESCRIPTION = "no description";
    static final String NO_GROUP = "no group";
    static final String GROUP_NAMED_AFTER_A_CLASS = "group named after a class";
    static final String OVER_60_CHARACTERS = "over 60 characters";
    static final String FULL_STOP_AT_THE_END = "full stop at the end";
    static final String NOT_A_COMMAND = "opens with a verb in the third person";
    static final String OVER_60_WORDS = "over 60 words";
    static final String NOT_OPENING_WITH_A_VERB = "does not open with a verb";
    static final String REPEATS_THE_SUMMARY = "repeats the summary";
    static final String ONLY_THE_STATUS = "only the name of its status";
    static final String NOT_ONE_SENTENCE = "not one sentence";
    static final String SENTENCE_OVER_20_WORDS = "sentence over 20 words";
    static final String COLON_OR_SEMICOLON = "colon or semicolon between parts";
    static final String FORBIDDEN_WORD = "forbidden word";
    static final String DASH = "dash";

    private static final int SUMMARY_CHARACTERS = 60;
    private static final int DESCRIPTION_WORDS = 60;
    private static final int SENTENCE_WORDS = 20;

    // A path holds its operations under these keys; other keys, such as "parameters", are not operations.
    private static final Set<String> METHODS =
            Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

    // The ending of a group named after a class, such as "user-controller" of springdoc or "UserController".
    private static final String CLASS_ENDING = "controller";

    // Only the letters of a group count: "user-controller", "UserController" and "User Controller" are one name.
    private static final Pattern NOT_A_LETTER = Pattern.compile("[^\\p{L}]");

    // The colon of a value, such as +02:00, has no space after it and stays.
    private static final Pattern JOINER = Pattern.compile(":\\s|;");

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

    // One line for every text against the rules, such as "GET /api/v1/countries, summary: over 60 characters".
    static List<String> textFaultsOf(JsonNode description) {
        List<String> faults = new ArrayList<>();
        for (Map.Entry<String, JsonNode> path : description.path("paths").properties()) {
            for (Map.Entry<String, JsonNode> entry : path.getValue().properties()) {
                if (METHODS.contains(entry.getKey())) {
                    String address = entry.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey();
                    textFaultsOfTheOperation(address, entry.getValue(), faults);
                }
            }
        }
        for (Map.Entry<String, JsonNode> schema :
                description.path("components").path("schemas").properties()) {
            fieldFaults("schema " + schema.getKey(), schema.getValue(), faults);
        }
        JsonNode about = description.path("info").path("description");
        if (about.isTextual()) {
            oneSentenceFaults("info", about.asText(), faults);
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

    private static void textFaultsOfTheOperation(String address, JsonNode operation, List<String> faults) {
        String summary = operation.path("summary").asText("");
        String place = address + ", summary";
        if (summary.length() > SUMMARY_CHARACTERS) {
            faults.add(place + ": " + OVER_60_CHARACTERS);
        }
        if (summary.endsWith(".")) {
            faults.add(place + ": " + FULL_STOP_AT_THE_END);
        }
        // A summary is a command, "Show" and not "Shows"; a command such as "Access" ends in "ss".
        String first = DescriptionTexts.firstWord(summary);
        if (first.endsWith("s") && !first.endsWith("ss")) {
            faults.add(place + ": " + NOT_A_COMMAND);
        }
        partFaults(place, summary, faults);
        String text = operation.path("description").asText("");
        if (!text.isBlank()) {
            String textPlace = address + ", description";
            if (DescriptionTexts.words(text) > DESCRIPTION_WORDS) {
                faults.add(textPlace + ": " + OVER_60_WORDS);
            }
            if (!DescriptionTexts.opensWithAVerb(text)) {
                faults.add(textPlace + ": " + NOT_OPENING_WITH_A_VERB);
            }
            if (!summary.isBlank() && text.toLowerCase(Locale.ROOT).contains(summary.toLowerCase(Locale.ROOT))) {
                faults.add(textPlace + ": " + REPEATS_THE_SUMMARY);
            }
            sentenceFaults(textPlace, text, faults);
        }
        for (JsonNode parameter : operation.path("parameters")) {
            describedFaults(address + ", parameter " + parameter.path("name").asText(), parameter, faults);
        }
        for (Map.Entry<String, JsonNode> answer : operation.path("responses").properties()) {
            answerFaults(address + ", answer " + answer.getKey(), answer.getKey(), answer.getValue(), faults);
        }
    }

    private static void answerFaults(String place, String code, JsonNode answer, List<String> faults) {
        String text = answer.path("description").asText("");
        if (code.startsWith("2") || code.equals("default")) {
            if (isOnlyTheStatus(code, text)) {
                faults.add(place + ": " + ONLY_THE_STATUS);
            }
            describedFaults(place, answer, faults);
        } else {
            // A refusal is "name: text" from ErrorCode, one after another, so only its words and dashes are checked.
            wordFaults(place, text, faults);
        }
        for (Map.Entry<String, JsonNode> header : answer.path("headers").properties()) {
            describedFaults(place + ", header " + header.getKey(), header.getValue(), faults);
        }
    }

    // A field is described only when it shows a sign of the rule, so a field without a text is no fault.
    private static void fieldFaults(String place, JsonNode schema, List<String> faults) {
        if (!schema.isObject()) {
            return;
        }
        for (Map.Entry<String, JsonNode> field : schema.path("properties").properties()) {
            String fieldPlace = place + ", field " + field.getKey();
            JsonNode text = field.getValue().path("description");
            if (text.isTextual()) {
                oneSentenceFaults(fieldPlace, text.asText(), faults);
            }
            fieldFaults(fieldPlace, field.getValue(), faults);
        }
        fieldFaults(place, schema.path("items"), faults);
    }

    private static void describedFaults(String place, JsonNode described, List<String> faults) {
        if (isBlank(described.path("description"))) {
            faults.add(place + ": " + NO_DESCRIPTION);
        } else {
            oneSentenceFaults(place, described.path("description").asText(), faults);
        }
    }

    private static void oneSentenceFaults(String place, String text, List<String> faults) {
        if (DescriptionTexts.sentences(text).size() != 1) {
            faults.add(place + ": " + NOT_ONE_SENTENCE);
        }
        sentenceFaults(place, text, faults);
    }

    private static void sentenceFaults(String place, String text, List<String> faults) {
        if (DescriptionTexts.sentences(text).stream()
                .anyMatch(sentence -> DescriptionTexts.words(sentence) > SENTENCE_WORDS)) {
            faults.add(place + ": " + SENTENCE_OVER_20_WORDS);
        }
        partFaults(place, text, faults);
    }

    private static void partFaults(String place, String text, List<String> faults) {
        if (JOINER.matcher(text).find()) {
            faults.add(place + ": " + COLON_OR_SEMICOLON);
        }
        wordFaults(place, text, faults);
    }

    private static void wordFaults(String place, String text, List<String> faults) {
        if (DescriptionTexts.hasForbiddenWord(text)) {
            faults.add(place + ": " + FORBIDDEN_WORD);
        }
        if (DescriptionTexts.hasDash(text)) {
            faults.add(place + ": " + DASH);
        }
    }

    // springdoc names a success without a text of its own by its status: "OK", "Created", "No Content".
    private static boolean isOnlyTheStatus(String code, String text) {
        if (!code.matches("\\d{3}")) {
            return false;
        }
        HttpStatus status = HttpStatus.resolve(Integer.parseInt(code));
        return status != null && status.getReasonPhrase().equalsIgnoreCase(text.strip());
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
