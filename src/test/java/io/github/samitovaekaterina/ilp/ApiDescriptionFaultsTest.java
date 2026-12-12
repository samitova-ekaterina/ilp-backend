package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ApiDescriptionFaultsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void anAddressWithANameADescriptionAndAGroupHasNoFault() throws Exception {
        // The parameters of the path are not an operation: they need no name of their own.
        JsonNode description = JSON.readTree("""
                {"paths": {"/api/v1/countries": {
                  "parameters": [],
                  "get": {"summary": "List the countries", "description": "The countries.", "tags": ["Countries"]}}}}
                """);

        assertThat(ApiDescriptionFaults.faultsOf(description)).isEmpty();
    }

    @Test
    void everyFaultIsFoundOnItsOwn() throws Exception {
        // Every address lacks one thing only, so one fault cannot hide another; "no text" comes in three forms.
        JsonNode description = JSON.readTree("""
                {"paths": {
                  "/a": {"get": {"description": "D", "tags": ["A"]}},
                  "/b": {"post": {"summary": "", "description": "D", "tags": ["A"]}},
                  "/c": {"put": {"summary": "S", "description": "   ", "tags": ["A"]}},
                  "/d": {"delete": {"summary": "S", "description": "D"}},
                  "/e": {"patch": {"summary": "S", "description": "D", "tags": []}},
                  "/f": {"get": {"summary": "S", "description": "D", "tags": ["User-Controller"]}}}}
                """);

        assertThat(ApiDescriptionFaults.faultsOf(description))
                .containsExactlyInAnyOrder(
                        "GET /a: " + ApiDescriptionFaults.NO_SUMMARY,
                        "POST /b: " + ApiDescriptionFaults.NO_SUMMARY,
                        "PUT /c: " + ApiDescriptionFaults.NO_DESCRIPTION,
                        "DELETE /d: " + ApiDescriptionFaults.NO_GROUP,
                        "PATCH /e: " + ApiDescriptionFaults.NO_GROUP,
                        "GET /f: " + ApiDescriptionFaults.GROUP_NAMED_AFTER_A_CLASS);
    }
}
