package io.github.samitovaekaterina.ilp.common.web;

import java.util.List;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

/** Refuses a value of a request whose kind is not the kind of its field, as 2 for true. */
@Configuration
public class RequestValues {

    private static final List<LogicalType> FIELDS =
            List.of(LogicalType.Textual, LogicalType.Boolean, LogicalType.Integer);

    private static final List<CoercionInputShape> KINDS = List.of(
            CoercionInputShape.EmptyString,
            CoercionInputShape.String,
            CoercionInputShape.Integer,
            CoercionInputShape.Float,
            CoercionInputShape.Boolean);

    @Bean
    JsonMapperBuilderCustomizer valuesOfTheirOwnKind() {
        // Jackson by itself turns 2 into true and 1 into "1", and the description of the API allows neither.
        return builder -> FIELDS.forEach(field -> builder.withCoercionConfig(
                field,
                // A value of the own kind of the field is read and not turned, so it is not refused here.
                config -> KINDS.forEach(kind -> config.setCoercion(kind, CoercionAction.Fail))));
    }
}
