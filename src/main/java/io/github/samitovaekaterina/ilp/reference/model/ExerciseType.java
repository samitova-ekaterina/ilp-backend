package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Map;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A type of exercises: how parsing recognises it and the schema its bodies and answers follow. */
@Entity
@Immutable
@Table(schema = "core", name = "exercise_type")
public class ExerciseType extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false, unique = true)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recognition_features", nullable = false)
    private Map<String, Object> recognitionFeatures;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "body_schema", nullable = false)
    private Map<String, Object> bodySchema;

    protected ExerciseType() {}

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public Map<String, Object> getRecognitionFeatures() {
        return FrozenJson.copyOfRequired(recognitionFeatures);
    }

    public Map<String, Object> getBodySchema() {
        return FrozenJson.copyOfRequired(bodySchema);
    }
}
