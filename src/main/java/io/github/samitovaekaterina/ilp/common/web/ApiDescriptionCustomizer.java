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
import java.util.stream.Collectors;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/** Adds to the API description what holds for every address: the request number, the error body, the refusals. */
@Component
public class ApiDescriptionCustomizer implements GlobalOpenApiCustomizer {

    static final String ERROR_SCHEMA = "Problem";

    static final String ERROR_MEDIA_TYPE = "application/problem+json";

    static final String TOKEN_HEADER = "X-XSRF-TOKEN";

    private static final Set<PathItem.HttpMethod> CHANGING = Set.of(
            PathItem.HttpMethod.POST, PathItem.HttpMethod.PUT, PathItem.HttpMethod.PATCH, PathItem.HttpMethod.DELETE);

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
                .addApiResponse("default", errorResponse("Any error. The body is the same for every status."));
        List<ErrorCode> noRight = new ArrayList<>();
        if (!OpenAddresses.isOpen(HttpMethod.valueOf(method.name()), address)) {
            operation.getResponses().addApiResponse("401", errorResponse(named(List.of(ErrorCode.UNAUTHENTICATED))));
            noRight.add(ErrorCode.FORBIDDEN);
        }
        if (CHANGING.contains(method)) {
            operation.addParametersItem(tokenHeader());
            noRight.add(ErrorCode.CSRF);
        }
        if (!noRight.isEmpty()) {
            operation.getResponses().addApiResponse("403", errorResponse(named(noRight)));
        }
        operation
                .getResponses()
                .values()
                .forEach(response -> response.addHeaderObject(RequestIdFilter.HEADER, requestIdHeader()));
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
                .description("The anti-forgery token: the value of the XSRF-TOKEN cookie that the server has given.")
                .required(true)
                .schema(typed("string"));
    }

    private static Header requestIdHeader() {
        return new Header()
                .description("The number the server gave to this request. The log lines of the request carry it too.")
                .required(true)
                .schema(typed("string"));
    }

    // The server sends every field of an answer, an empty one as null, so all of them are marked as required.
    private static void requireEveryFieldOfTheAnswers(OpenAPI openApi) {
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        // The error body is left out: it names its required fields itself, two of its fields are not always sent.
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

        Schema<?> errors = typed("array").description("Only when the input is invalid: what to correct.");
        errors.setItems(violation);

        Schema<?> problem = typed("object");
        problem.addProperty("title", typed("string"));
        problem.addProperty("status", typed("integer").description("The HTTP status of the answer."));
        problem.addProperty("detail", typed("string"));
        problem.addProperty("instance", typed("string"));
        problem.addProperty("code", typed("string").description("The permanent name of the error."));
        problem.addProperty("requestId", typed("string").description("The same number as in the X-Request-Id header."));
        problem.addProperty("errors", errors);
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
