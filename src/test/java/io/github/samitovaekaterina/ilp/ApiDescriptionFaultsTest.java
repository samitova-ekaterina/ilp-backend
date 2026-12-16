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
                  "get": {"summary": "List the countries", "description": "Returns the countries.",
                          "tags": ["Countries"]}}}}
                """);

        assertThat(ApiDescriptionFaults.faultsOf(description)).isEmpty();
    }

    @Test
    void everyFaultIsFoundOnItsOwn() throws Exception {
        // One fault per address, so one cannot hide another; "no text" and a group by class come in three forms each.
        JsonNode description = JSON.readTree("""
                {"paths": {
                  "/a": {"get": {"description": "D", "tags": ["A"]}},
                  "/b": {"post": {"summary": "", "description": "D", "tags": ["A"]}},
                  "/c": {"put": {"summary": "S", "description": "   ", "tags": ["A"]}},
                  "/d": {"delete": {"summary": "S", "description": "D"}},
                  "/e": {"patch": {"summary": "S", "description": "D", "tags": []}},
                  "/f": {"get": {"summary": "S", "description": "D", "tags": ["User-Controller"]}},
                  "/g": {"get": {"summary": "S", "description": "D", "tags": ["UserController"]}},
                  "/h": {"post": {"summary": "S", "description": "D", "tags": ["User Controller"]}}}}
                """);

        assertThat(ApiDescriptionFaults.faultsOf(description))
                .containsExactlyInAnyOrder(
                        "GET /a: " + ApiDescriptionFaults.NO_SUMMARY,
                        "POST /b: " + ApiDescriptionFaults.NO_SUMMARY,
                        "PUT /c: " + ApiDescriptionFaults.NO_DESCRIPTION,
                        "DELETE /d: " + ApiDescriptionFaults.NO_GROUP,
                        "PATCH /e: " + ApiDescriptionFaults.NO_GROUP,
                        "GET /f: " + ApiDescriptionFaults.GROUP_NAMED_AFTER_A_CLASS,
                        "GET /g: " + ApiDescriptionFaults.GROUP_NAMED_AFTER_A_CLASS,
                        "POST /h: " + ApiDescriptionFaults.GROUP_NAMED_AFTER_A_CLASS);
    }

    @Test
    void textsThatKeepEveryRuleHaveNoFault() throws Exception {
        // A refusal keeps "name: text" from ErrorCode, a value keeps its colon, a field may go without a text.
        JsonNode description = JSON.readTree("""
                {"info": {"description": "Interactive learning from PDF materials, with exercises."},
                 "paths": {"/api/v1/groups/{id}/membership": {
                   "parameters": [],
                   "delete": {
                     "summary": "Leave a group",
                     "description": "Takes the signed-in user out of the group. The work done in it stays.",
                     "parameters": [{"name": "id", "in": "path", "description": "The short value of the group."}],
                     "responses": {
                       "204": {"description": "The user is out of the group.",
                               "headers": {"X-Request-Id": {"description": "The number of this request."}}},
                       "409": {"description": "invitation.expired: The time has passed. invitation.revoked: Revoked."},
                       "default": {"description": "Any error, with the same body for every status."}}}}},
                 "components": {"schemas": {"Problem": {"properties": {
                   "title": {"type": "string"},
                   "startedAt": {"description": "The moment the link began, such as 2026-12-15T20:00:00Z."},
                   "errors": {
                     "description": "What to correct, only when the input is invalid.",
                     "items": {"properties": {"code": {"description": "The permanent name of the reason."}}}}}}}}}
                """);

        assertThat(ApiDescriptionFaults.textFaultsOf(description)).isEmpty();
    }

    @Test
    void everyTextFaultIsFoundOnItsOwn() throws Exception {
        // One fault per place, so one cannot hide another: /a has a summary of 61 characters, /d 61 words.
        JsonNode description = JSON.readTree("""
                {"info": {"description": "Interactive learning: exercises and repetition."},
                 "paths": {
                  "/a": {"get": {"summary": "Show the groups of the signed-in teacher with all the members"}},
                  "/b": {"get": {"summary": "Show the groups."}},
                  "/c": {"get": {"summary": "Returns the groups"}},
                  "/d": {"get": {"description": "Returns the groups of the teacher, each with its name, its language, \
                its invitation and its members. The list holds every group the teacher has made, the oldest first, \
                in one answer. A group that has no members yet is shown too, with an empty list of members. \
                Only teachers may use it, and only their own groups are ever found."}},
                  "/e": {"get": {"description": "The groups of the teacher."}},
                  "/f": {"get": {"description": "Refuses a group of another teacher."}},
                  "/g": {"get": {"summary": "Show the groups",
                                 "description": "Returns the groups. Show the groups to the teacher only."}},
                  "/h": {"get": {"responses": {"200": {"description": "OK"}}}},
                  "/i": {"get": {"parameters": [{"name": "id", "in": "path"}]}},
                  "/j": {"get": {"parameters": [{"name": "id", "in": "path",
                                                 "description": "The group. It is short."}]}},
                  "/k": {"get": {"responses": {"200": {"description": "The groups of the teacher with their names, \
                their languages, their invitations, their members and the moments they were first made."}}}},
                  "/l": {"get": {"responses": {"200": {"description": "The groups: every one of them."}}}},
                  "/m": {"get": {"description": "Returns the groups the person sees."}},
                  "/n": {"get": {"description": "Returns the groups \u2014 all of them."}},
                  "/o": {"get": {"responses": {"200": {"description": "The groups.",
                                 "headers": {"X-Request-Id": {"description": "The number. It is unique."}}}}}},
                  "/p": {"get": {"responses": {"409": {"description": "group.taken: The person has the group."}}}},
                  "/q": {"get": {"responses": {"default": {"description": "Any error. The body is the same."}}}}},
                 "components": {"schemas": {
                  "Group": {"properties": {"name": {"description": "Not blank; at most 100 characters."}}},
                  "Problem": {"properties": {"errors": {
                    "items": {"properties": {"code": {"description": "The name. Of the reason."}}}}}}}}}
                """);

        assertThat(ApiDescriptionFaults.textFaultsOf(description))
                .containsExactlyInAnyOrder(
                        "GET /a, summary: " + ApiDescriptionFaults.OVER_60_CHARACTERS,
                        "GET /b, summary: " + ApiDescriptionFaults.FULL_STOP_AT_THE_END,
                        "GET /c, summary: " + ApiDescriptionFaults.NOT_A_COMMAND,
                        "GET /d, description: " + ApiDescriptionFaults.OVER_60_WORDS,
                        "GET /e, description: " + ApiDescriptionFaults.NOT_OPENING_WITH_A_VERB,
                        "GET /f, description: " + ApiDescriptionFaults.NOT_OPENING_WITH_A_VERB,
                        "GET /g, description: " + ApiDescriptionFaults.REPEATS_THE_SUMMARY,
                        "GET /h, answer 200: " + ApiDescriptionFaults.ONLY_THE_STATUS,
                        "GET /i, parameter id: " + ApiDescriptionFaults.NO_DESCRIPTION,
                        "GET /j, parameter id: " + ApiDescriptionFaults.NOT_ONE_SENTENCE,
                        "GET /k, answer 200: " + ApiDescriptionFaults.SENTENCE_OVER_20_WORDS,
                        "GET /l, answer 200: " + ApiDescriptionFaults.COLON_OR_SEMICOLON,
                        "GET /m, description: " + ApiDescriptionFaults.FORBIDDEN_WORD,
                        "GET /n, description: " + ApiDescriptionFaults.DASH,
                        "GET /o, answer 200, header X-Request-Id: " + ApiDescriptionFaults.NOT_ONE_SENTENCE,
                        "GET /p, answer 409: " + ApiDescriptionFaults.FORBIDDEN_WORD,
                        "GET /q, answer default: " + ApiDescriptionFaults.NOT_ONE_SENTENCE,
                        "schema Group, field name: " + ApiDescriptionFaults.COLON_OR_SEMICOLON,
                        "schema Problem, field errors, field code: " + ApiDescriptionFaults.NOT_ONE_SENTENCE,
                        "info: " + ApiDescriptionFaults.COLON_OR_SEMICOLON);
    }
}
