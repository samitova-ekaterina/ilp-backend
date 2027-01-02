package io.github.samitovaekaterina.ilp.common.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.OpenAddresses;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;

/** Completes the API description with the request number, the error body and the refusals of every address. */
@Component
public class ApiDescriptionCustomizer implements GlobalOpenApiCustomizer, OperationCustomizer {

    static final String ERROR_SCHEMA = "Problem";

    static final String ERROR_MEDIA_TYPE = "application/problem+json";

    static final String TOKEN_HEADER = "X-XSRF-TOKEN";

    // Added here to every address that can give them, so no address names them in @Refuses.
    public static final Set<ErrorCode> COMMON_REFUSALS =
            Set.of(ErrorCode.UNAUTHENTICATED, ErrorCode.FORBIDDEN, ErrorCode.CSRF);

    private static final Set<PathItem.HttpMethod> CHANGING = Set.of(
            PathItem.HttpMethod.POST, PathItem.HttpMethod.PUT, PathItem.HttpMethod.PATCH, PathItem.HttpMethod.DELETE);

    // Called for each address before customise: its own refusals stand first, the common ones join them later.
    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        Refuses refuses = handlerMethod.getMethodAnnotation(Refuses.class);
        if (refuses != null) {
            describeOwnRefusals(operation, List.of(refuses.value()));
        }
        // Such an address refuses a client that does not take JSON before it changes anything.
        RequestMapping mapping =
                AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), RequestMapping.class);
        if (mapping != null && mapping.produces().length > 0) {
            operation
                    .getResponses()
                    .addApiResponse(
                            "406",
                            errorResponse("The client does not take JSON. " + named(List.of(ErrorCode.BAD_REQUEST))));
        }
        // The library marks a body of JSON as required, but not a form with a file.
        if (operation.getRequestBody() != null && operation.getRequestBody().getRequired() == null) {
            operation.getRequestBody().setRequired(true);
        }
        return operation;
    }

    @Override
    public void customise(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        openApi.getComponents().addSchemas(ERROR_SCHEMA, errorSchema());
        openApi.getPaths()
                .forEach((address, path) ->
                        path.readOperationsMap().forEach((method, operation) -> describe(operation, method, address)));
        requireEveryFieldOfTheAnswers(openApi);
        // Last: the required fields are found through "$ref", which this step replaces with "anyOf".
        describeNullableReferences(openApi);
    }

    private static void describe(Operation operation, PathItem.HttpMethod method, String address) {
        // "default" stands for every status that has no description of its own: all errors share one body.
        operation
                .getResponses()
                .addApiResponse("default", errorResponse("Any error, with the same body for every status."));
        List<ErrorCode> noRight = new ArrayList<>();
        if (!OpenAddresses.isOpen(HttpMethod.valueOf(method.name()), address)) {
            addCommon(operation, "401", List.of(ErrorCode.UNAUTHENTICATED));
            noRight.add(ErrorCode.FORBIDDEN);
        }
        if (CHANGING.contains(method)) {
            operation.addParametersItem(tokenHeader());
            noRight.add(ErrorCode.CSRF);
        }
        if (!noRight.isEmpty()) {
            addCommon(operation, "403", noRight);
        }
        operation
                .getResponses()
                .values()
                .forEach(response -> response.addHeaderObject(RequestIdFilter.HEADER, requestIdHeader()));
    }

    // The order of the list of errors, not of the mark: the saved description stays when the mark is reordered.
    private static void describeOwnRefusals(Operation operation, List<ErrorCode> refusals) {
        Map<Integer, List<ErrorCode>> byStatus = new TreeMap<>();
        for (ErrorCode error : ErrorCode.values()) {
            if (refusals.contains(error)) {
                byStatus.computeIfAbsent(error.getStatus().value(), status -> new ArrayList<>())
                        .add(error);
            }
        }
        byStatus.forEach((status, errors) -> {
            ApiResponse answer = errorResponse(named(errors));
            if (errors.contains(ErrorCode.TOO_MANY_ATTEMPTS)) {
                answer.addHeaderObject(HttpHeaders.RETRY_AFTER, retryAfterHeader());
            }
            operation.getResponses().addApiResponse(String.valueOf(status), answer);
        });
    }

    // A refusal of the address itself under the same status stays, after the common ones.
    private static void addCommon(Operation operation, String status, List<ErrorCode> common) {
        ApiResponse own = operation.getResponses().get(status);
        if (own == null) {
            operation.getResponses().addApiResponse(status, errorResponse(named(common)));
        } else {
            own.setDescription(named(common) + " " + own.getDescription());
        }
    }

    private static ApiResponse errorResponse(String description) {
        Schema<?> reference = new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA);
        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType(ERROR_MEDIA_TYPE, new MediaType().schema(reference)));
    }

    // The names and texts come from the list of errors, so the description cannot differ from the answers.
    private static String named(List<ErrorCode> errors) {
        return errors.stream()
                .map(error -> error.getCode() + ": " + error.getDetail())
                .collect(Collectors.joining(" "));
    }

    private static Parameter tokenHeader() {
        return new HeaderParameter()
                .name(TOKEN_HEADER)
                .description("The anti-forgery token, the value of the XSRF-TOKEN cookie that the server has given.")
                .required(true)
                .schema(typed("string"));
    }

    private static Header retryAfterHeader() {
        return new Header()
                .description("The number of whole seconds to wait before the next attempt.")
                .required(true)
                .schema(typed("integer"));
    }

    private static Header requestIdHeader() {
        return new Header()
                .description("The number the server gave to this request.")
                .required(true)
                .schema(typed("string"));
    }

    // The server sends every field of an answer, an empty one as null, so all of them are marked as required.
    private static void requireEveryFieldOfTheAnswers(OpenAPI openApi) {
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        // The error body is left out: it names its required fields itself, some of its fields are not always sent.
        Set<String> done = new HashSet<>(Set.of(ERROR_SCHEMA));
        for (PathItem path : openApi.getPaths().values()) {
            for (Operation operation : path.readOperations()) {
                for (ApiResponse response : operation.getResponses().values()) {
                    if (response.getContent() != null) {
                        response.getContent().values().forEach(media -> require(media.getSchema(), schemas, done));
                    }
                }
            }
        }
    }

    private static void require(Schema<?> schema, Map<String, Schema> schemas, Set<String> done) {
        if (schema == null) {
            return;
        }
        if (schema.get$ref() != null) {
            String name = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            // A schema is visited once: one that refers to itself would otherwise never end.
            if (done.add(name)) {
                require(schemas.get(name), schemas, done);
            }
            return;
        }
        require(schema.getItems(), schemas, done);
        if (schema.getProperties() != null) {
            schema.setRequired(List.copyOf(schema.getProperties().keySet()));
            schema.getProperties().values().forEach(property -> require(property, schemas, done));
        }
    }

    // A type written beside "$ref" does not let null through: the schema referred to still demands an object.
    private static void describeNullableReferences(OpenAPI openApi) {
        for (Schema<?> schema : openApi.getComponents().getSchemas().values()) {
            if (schema.getProperties() != null) {
                schema.getProperties().replaceAll((name, field) -> nullableReference(field));
            }
        }
    }

    private static Schema<?> nullableReference(Schema<?> field) {
        if (field.get$ref() == null
                || field.getTypes() == null
                || !field.getTypes().contains("null")) {
            return field;
        }
        Schema<?> either = new Schema<>();
        either.addAnyOfItem(new Schema<>().$ref(field.get$ref()));
        either.addAnyOfItem(typed("null"));
        either.setDescription(field.getDescription());
        return either;
    }

    private static Schema<?> errorSchema() {
        Schema<?> violation = typed("object");
        violation.addProperty("field", typed("string").description("The form field or request parameter to correct."));
        violation.addProperty("code", typed("string").description("The permanent name of the reason."));
        violation.setRequired(List.of("field", "code"));

        Schema<?> errors = typed("array").description("What to correct, only when the input is invalid.");
        errors.setItems(violation);

        Schema<?> problem = typed("object");
        problem.addProperty("title", typed("string"));
        problem.addProperty("status", typed("integer").description("The HTTP status of the answer."));
        problem.addProperty("detail", typed("string"));
        problem.addProperty("instance", typed("string"));
        problem.addProperty("code", typed("string").description("The permanent name of the error."));
        problem.addProperty("requestId", typed("string").description("The same number as in the X-Request-Id header."));
        problem.addProperty("errors", errors);
        problem.addProperty(
                "pendingFlagCount",
                typed("integer").description("The flagged places left to check, only in material.places-not-checked."));
        problem.addProperty(
                "readyExerciseCount",
                typed("integer").description("The exercises ready to approve, only in material.places-not-checked."));
        Schema<?> exercises =
                typed("array").description("The ids of the damaged exercises, only in exercise.body-invalid.");
        exercises.setItems(typed("string"));
        problem.addProperty("exercises", exercises);
        problem.setRequired(List.of("title", "status", "detail", "code", "requestId"));
        return problem;
    }

    // Both ways of naming the type are set: version 3.1 of the description format reads one, version 3.0 the other.
    private static Schema<?> typed(String type) {
        Schema<?> schema = new Schema<>();
        schema.setType(type);
        schema.addType(type);
        return schema;
    }
}
