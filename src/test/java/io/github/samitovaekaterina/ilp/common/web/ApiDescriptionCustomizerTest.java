package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.method.HandlerMethod;

class ApiDescriptionCustomizerTest {

    // Not in the list of open addresses, so it stands for every closed one.
    private static final String CLOSED = "/api/v1/items";

    private static final String OPEN = "/api/v1/languages";

    private final ApiDescriptionCustomizer customizer = new ApiDescriptionCustomizer();

    @Test
    void everyAnswerGetsTheRequestNumberHeader() {
        OpenAPI description = describing(CLOSED, PathItem.HttpMethod.GET);

        customizer.customise(description);

        ApiResponses answers = answers(description, CLOSED, PathItem.HttpMethod.GET);
        assertThat(answers).containsOnlyKeys("200", "401", "403", "default");
        for (ApiResponse answer : answers.values()) {
            assertThat(answer.getHeaders()).containsOnlyKeys("X-Request-Id");
            assertThat(answer.getHeaders().get("X-Request-Id").getRequired()).isTrue();
        }
        Schema<?> header = answers.get("200").getHeaders().get("X-Request-Id").getSchema();
        assertThat(header.getTypes()).containsExactly("string");
    }

    @Test
    void everyOperationGetsTheCommonErrorAnswer() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);

        customizer.customise(description);

        ApiResponse error = answers(description, OPEN, PathItem.HttpMethod.GET).get("default");
        assertThat(error.getDescription()).isEqualTo("Any error, with the same body for every status.");
        assertThatItHasTheErrorBody(error);
    }

    @Test
    void theErrorSchemaListsTheFieldsOfTheErrorBody() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);

        customizer.customise(description);

        Schema<?> problem = description.getComponents().getSchemas().get("Problem");
        assertThat(problem.getProperties())
                .containsOnlyKeys(
                        "title",
                        "status",
                        "detail",
                        "instance",
                        "code",
                        "requestId",
                        "errors",
                        "pendingFlagCount",
                        "readyExerciseCount",
                        "exercises");
        assertThat(problem.getRequired()).containsExactlyInAnyOrder("title", "status", "detail", "code", "requestId");
        Schema<?> status = problem.getProperties().get("status");
        assertThat(status.getType()).isEqualTo("integer");
        assertThat(status.getTypes()).containsExactly("integer");

        Schema<?> errors = problem.getProperties().get("errors");
        assertThat(errors.getTypes()).containsExactly("array");
        assertThat(errors.getItems().getProperties()).containsOnlyKeys("field", "code");
        assertThat(errors.getItems().getRequired()).containsExactlyInAnyOrder("field", "code");
        assertThat(problem.getProperties().get("exercises").getItems().getTypes())
                .containsExactly("string");
    }

    @Test
    void aClosedAddressGetsTheAnswersNotSignedInAndNoRight() {
        OpenAPI description = describing(CLOSED, PathItem.HttpMethod.GET);

        customizer.customise(description);

        ApiResponses answers = answers(description, CLOSED, PathItem.HttpMethod.GET);
        assertThat(answers.get("401").getDescription()).isEqualTo("auth.unauthenticated: Sign in to continue.");
        assertThat(answers.get("403").getDescription())
                .isEqualTo("auth.forbidden: This action is not allowed for the account.");
        assertThatItHasTheErrorBody(answers.get("401"));
        assertThatItHasTheErrorBody(answers.get("403"));
    }

    @Test
    void anOpenAddressGetsNoRefusals() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);

        customizer.customise(description);

        assertThat(answers(description, OPEN, PathItem.HttpMethod.GET)).containsOnlyKeys("200", "default");
    }

    @ParameterizedTest
    @EnumSource(
            value = PathItem.HttpMethod.class,
            names = {"POST", "PUT", "PATCH", "DELETE"})
    void aChangingRequestNeedsTheAntiForgeryTokenInAHeader(PathItem.HttpMethod method) {
        OpenAPI description = describing(CLOSED, method);

        customizer.customise(description);

        List<Parameter> parameters = operation(description, CLOSED, method).getParameters();
        assertThat(parameters).hasSize(1);
        Parameter token = parameters.get(0);
        assertThat(token.getName()).isEqualTo("X-XSRF-TOKEN");
        assertThat(token.getIn()).isEqualTo("header");
        assertThat(token.getRequired()).isTrue();
        Schema<?> type = token.getSchema();
        assertThat(type.getTypes()).containsExactly("string");
        assertThat(answers(description, CLOSED, method).get("403").getDescription())
                .isEqualTo("auth.forbidden: This action is not allowed for the account."
                        + " auth.csrf: The request has no valid anti-forgery token.");
    }

    @ParameterizedTest
    @EnumSource(
            value = PathItem.HttpMethod.class,
            names = {"GET", "HEAD", "OPTIONS", "TRACE"})
    void aReadingRequestNeedsNoToken(PathItem.HttpMethod method) {
        OpenAPI description = describing(CLOSED, method);

        customizer.customise(description);

        assertThat(operation(description, CLOSED, method).getParameters()).isNull();
        assertThat(answers(description, CLOSED, method).get("403").getDescription())
                .doesNotContain("auth.csrf");
    }

    @Test
    void theOwnRefusalsOfAnAddressStandUnderTheirStatuses() throws Exception {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Operation operation = operation(description, OPEN, PathItem.HttpMethod.GET);

        Operation customized = customizer.customize(operation, address("missingOrWrong"));
        customizer.customise(description);

        assertThat(customized).isSameAs(operation);
        ApiResponses answers = operation.getResponses();
        assertThat(answers).containsOnlyKeys("200", "400", "404", "default");
        assertThat(answers.get("400").getDescription())
                .isEqualTo("common.bad-request: The request cannot be processed as it was sent.");
        assertThat(answers.get("404").getDescription())
                .isEqualTo("common.not-found: The requested address does not exist.");
        assertThatItHasTheErrorBody(answers.get("400"));
        assertThatItHasTheErrorBody(answers.get("404"));
        assertThat(answers.get("404").getHeaders()).containsOnlyKeys("X-Request-Id");
    }

    @Test
    void twoRefusalsOfOneStatusShareOneAnswerInTheOrderOfTheListOfErrors() throws Exception {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Operation operation = operation(description, OPEN, PathItem.HttpMethod.GET);

        customizer.customize(operation, address("revokedOrExpired"));

        assertThat(operation.getResponses()).containsOnlyKeys("200", "409");
        assertThat(operation.getResponses().get("409").getDescription())
                .isEqualTo("invitation.expired: The time of the invitation has passed."
                        + " invitation.revoked: The teacher has revoked the invitation.");
    }

    @Test
    void aRefusalThatPassesWithTimeDescribesTheRetryAfterHeader() throws Exception {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Operation operation = operation(description, OPEN, PathItem.HttpMethod.GET);

        customizer.customize(operation, address("tooOften"));
        customizer.customise(description);

        ApiResponse answer = operation.getResponses().get("429");
        assertThat(answer.getDescription())
                .isEqualTo("auth.too-many-attempts: Too many attempts. Try again after a pause.");
        assertThat(answer.getHeaders()).containsOnlyKeys("Retry-After", "X-Request-Id");
        Header wait = answer.getHeaders().get("Retry-After");
        assertThat(wait.getDescription()).isEqualTo("The number of whole seconds to wait before the next attempt.");
        assertThat(wait.getRequired()).isTrue();
        assertThat(wait.getSchema().getTypes()).containsExactly("integer");
    }

    @Test
    void anAddressWithoutOwnRefusalsGetsNoMoreAnswers() throws Exception {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Operation operation = operation(description, OPEN, PathItem.HttpMethod.GET);

        customizer.customize(operation, address("noOwnRefusals"));
        customizer.customize(operation, address("notMarked"));

        assertThat(operation.getResponses()).containsOnlyKeys("200");
    }

    @Test
    void anAddressThatNamesTheTypeOfItsAnswerRefusesAClientThatDoesNotTakeIt() throws Exception {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.POST);
        Operation operation = operation(description, OPEN, PathItem.HttpMethod.POST);

        customizer.customize(operation, address("withoutAType"));
        assertThat(operation.getResponses()).containsOnlyKeys("200");

        customizer.customize(operation, address("answersWithJson"));
        customizer.customise(description);

        ApiResponse answer = operation.getResponses().get("406");
        assertThat(answer.getDescription())
                .isEqualTo("The client does not take JSON."
                        + " common.bad-request: The request cannot be processed as it was sent.");
        assertThatItHasTheErrorBody(answer);
        assertThat(answer.getHeaders()).containsOnlyKeys("X-Request-Id");
    }

    @Test
    void anOwnRefusalOfAClosedAddressJoinsTheCommonAnswerOfItsStatus() throws Exception {
        OpenAPI description = describing(CLOSED, PathItem.HttpMethod.POST);
        Operation operation = operation(description, CLOSED, PathItem.HttpMethod.POST);

        customizer.customize(operation, address("wrongPassword"));
        customizer.customise(description);

        ApiResponse answer = operation.getResponses().get("401");
        assertThat(answer.getDescription())
                .isEqualTo("auth.unauthenticated: Sign in to continue."
                        + " auth.invalid-credentials: The e-mail address or the password is wrong.");
        assertThatItHasTheErrorBody(answer);
    }

    @Test
    void theHeaderInTheDescriptionIsTheOneSpringSecurityReads() {
        String expected = CookieCsrfTokenRepository.withHttpOnlyFalse()
                .generateToken(new MockHttpServletRequest())
                .getHeaderName();

        assertThat(ApiDescriptionCustomizer.TOKEN_HEADER).isEqualTo(expected);
    }

    @Test
    void everyFieldOfAnAnswerIsRequired() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Schema<?> item = objectWith("name", "code");
        description.components(new Components().addSchemas("Item", item));
        ApiResponse answer = answers(description, OPEN, PathItem.HttpMethod.GET).get("200");
        answer.content(json(new ArraySchema().items(to("Item"))));

        customizer.customise(description);

        assertThat(item.getRequired()).containsExactly("code", "name");
    }

    @Test
    void theFieldsOfAnAnswerInsideAnAnswerAreRequiredToo() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Schema<?> owner = objectWith("name");
        Schema<?> place = objectWith("room");
        Schema<?> item = objectWith("code");
        item.addProperty("owner", to("Owner"));
        item.addProperty("place", place);
        description.components(new Components().addSchemas("Item", item).addSchemas("Owner", owner));
        answers(description, OPEN, PathItem.HttpMethod.GET).get("200").content(json(to("Item")));

        customizer.customise(description);

        assertThat(item.getRequired()).containsExactly("code", "owner", "place");
        assertThat(owner.getRequired()).containsExactly("name");
        assertThat(place.getRequired()).containsExactly("room");
    }

    @Test
    void anAnswerThatRefersToItselfIsDescribedOnce() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Schema<?> folder = objectWith("name");
        folder.addProperty("parent", to("Folder"));
        description.components(new Components().addSchemas("Folder", folder));
        answers(description, OPEN, PathItem.HttpMethod.GET).get("200").content(json(to("Folder")));

        customizer.customise(description);

        assertThat(folder.getRequired()).containsExactly("name", "parent");
    }

    @Test
    void theFieldsOfARequestStayAsTheCodeMarkedThem() {
        OpenAPI description = describing(CLOSED, PathItem.HttpMethod.POST);
        Schema<?> request = objectWith("code", "name");
        description.components(new Components().addSchemas("ItemRequest", request));
        operation(description, CLOSED, PathItem.HttpMethod.POST)
                .requestBody(new RequestBody().content(json(to("ItemRequest"))));

        customizer.customise(description);

        assertThat(request.getRequired()).isNull();
    }

    @Test
    void aFieldThatRefersToAnotherSchemaAndMayBeNullIsThatSchemaOrNull() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Schema<?> invitation = to("Invitation").description("Null when it is revoked.");
        invitation.addType("object");
        invitation.addType("null");
        Schema<?> group = objectWith("name");
        group.addProperty("invitation", invitation);
        description.components(
                new Components().addSchemas("Group", group).addSchemas("Invitation", objectWith("code")));
        answers(description, OPEN, PathItem.HttpMethod.GET).get("200").content(json(to("Group")));

        customizer.customise(description);

        Schema<?> field = group.getProperties().get("invitation");
        assertThat(field.get$ref()).isNull();
        assertThat(field.getAnyOf())
                .extracting(Schema::get$ref)
                .containsExactly("#/components/schemas/Invitation", null);
        assertThat(field.getAnyOf().get(1).getTypes()).containsExactly("null");
        assertThat(field.getDescription()).isEqualTo("Null when it is revoked.");
        assertThat(description.getComponents().getSchemas().get("Invitation").getRequired())
                .containsExactly("code");
    }

    @Test
    void aReferenceThatIsNeverNullAndAFieldThatMayBeNullWithoutAReferenceStayAsTheyAre() {
        OpenAPI description = describing(OPEN, PathItem.HttpMethod.GET);
        Schema<?> owner = to("Owner");
        Schema<?> nickname = new Schema<>();
        nickname.addType("string");
        nickname.addType("null");
        Schema<?> item = objectWith("code");
        item.addProperty("owner", owner);
        item.addProperty("nickname", nickname);
        description.components(new Components().addSchemas("Item", item).addSchemas("Owner", objectWith("name")));
        answers(description, OPEN, PathItem.HttpMethod.GET).get("200").content(json(to("Item")));

        customizer.customise(description);

        assertThat(item.getProperties().get("owner")).isSameAs(owner);
        assertThat(item.getProperties().get("nickname")).isSameAs(nickname);
    }

    private static void assertThatItHasTheErrorBody(ApiResponse answer) {
        assertThat(answer.getContent()).containsOnlyKeys("application/problem+json");
        assertThat(answer.getContent()
                        .get("application/problem+json")
                        .getSchema()
                        .get$ref())
                .isEqualTo("#/components/schemas/Problem");
    }

    @Test
    void theBodyOfARequestIsRequiredUnlessTheAddressSaysOtherwise() throws NoSuchMethodException {
        Operation form = new Operation().requestBody(new RequestBody());
        Operation mayBeEmpty = new Operation().requestBody(new RequestBody().required(false));

        customizer.customize(form, address("notMarked"));
        customizer.customize(mayBeEmpty, address("notMarked"));

        assertThat(form.getRequestBody().getRequired()).isTrue();
        assertThat(mayBeEmpty.getRequestBody().getRequired()).isFalse();
    }

    private static HandlerMethod address(String name) throws NoSuchMethodException {
        return new HandlerMethod(new Addresses(), name);
    }

    private static OpenAPI describing(String address, PathItem.HttpMethod method) {
        ApiResponses answers = new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"));
        PathItem path = new PathItem();
        path.operation(method, new Operation().responses(answers));
        return new OpenAPI().paths(new Paths().addPathItem(address, path));
    }

    private static Operation operation(OpenAPI description, String address, PathItem.HttpMethod method) {
        return description.getPaths().get(address).readOperationsMap().get(method);
    }

    private static ApiResponses answers(OpenAPI description, String address, PathItem.HttpMethod method) {
        return operation(description, address, method).getResponses();
    }

    private static Schema<?> objectWith(String... fields) {
        Schema<?> object = new Schema<>();
        for (String field : fields) {
            object.addProperty(field, new Schema<>());
        }
        return object;
    }

    private static Schema<?> to(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    private static Content json(Schema<?> schema) {
        return new Content().addMediaType("application/json", new MediaType().schema(schema));
    }

    // Methods marked as the methods of addresses are: the customizer reads only the mark.
    static class Addresses {

        @Refuses({ErrorCode.NOT_FOUND, ErrorCode.BAD_REQUEST})
        public void missingOrWrong() {}

        @Refuses({ErrorCode.INVITATION_REVOKED, ErrorCode.INVITATION_EXPIRED})
        public void revokedOrExpired() {}

        @Refuses({ErrorCode.TOO_MANY_ATTEMPTS})
        public void tooOften() {}

        @Refuses({})
        public void noOwnRefusals() {}

        public void notMarked() {}

        @Refuses({ErrorCode.INVALID_CREDENTIALS})
        public void wrongPassword() {}

        @PostMapping("/example")
        public void withoutAType() {}

        @PostMapping(path = "/example", produces = "application/json")
        public void answersWithJson() {}
    }
}
