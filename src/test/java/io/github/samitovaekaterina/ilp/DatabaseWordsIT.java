package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EnumeratedValue;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** A word missing in an enum breaks the reading of a row, and a word unknown to the database breaks the saving. */
class DatabaseWordsIT extends IntegrationTestBase {

    private static final Pattern WORD = Pattern.compile("'([^']*)'::text");

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void everyEnumOfATableClassHasExactlyTheWordsTheDatabaseAllows() {
        Map<String, Set<String>> inTheCode = new TreeMap<>();
        Map<String, Set<String>> inTheDatabase = new TreeMap<>();
        for (EntityType<?> entity : entityManagerFactory.getMetamodel().getEntities()) {
            Table table = entity.getJavaType().getAnnotation(Table.class);
            for (Attribute<?, ?> attribute : entity.getAttributes()) {
                if (attribute.getJavaType().isEnum()) {
                    String tableName = table.schema() + "." + table.name();
                    String column = columnOf((Field) attribute.getJavaMember());
                    inTheCode.put(tableName + "." + column, wordsOf(attribute.getJavaType()));
                    inTheDatabase.put(tableName + "." + column, wordsAllowedIn(tableName, column));
                }
            }
        }

        // Both sides would be equal and empty if the search above found nothing.
        assertThat(inTheCode)
                .containsKeys("core.material.processing_status", "core.parsing_run.outcome", "core.app_user.age_group")
                .isEqualTo(inTheDatabase);
    }

    // The comparison above sees a set of words, so it does not notice two constants that swapped their words.
    @Test
    void everyConstantCarriesTheWordOfItsOwnName() {
        Map<String, String> wrong = new TreeMap<>();
        for (EntityType<?> entity : entityManagerFactory.getMetamodel().getEntities()) {
            for (Attribute<?, ?> attribute : entity.getAttributes()) {
                if (attribute.getJavaType().isEnum()) {
                    wrong.putAll(constantsWithAnotherWord(attribute.getJavaType()));
                }
            }
        }

        // A name in Java cannot begin with a digit.
        assertThat(wrong).isEqualTo(Map.of("AgeGroup.FROM_14_TO_17", "14-17"));
    }

    private static Map<String, String> constantsWithAnotherWord(Class<?> enumType) {
        return Stream.of(enumType.getEnumConstants())
                .map(constant -> (Enum<?>) constant)
                .filter(constant -> !constant.name().toLowerCase(Locale.ROOT).equals(wordOf(constant)))
                .collect(Collectors.toMap(
                        constant -> enumType.getSimpleName() + "." + constant.name(), DatabaseWordsIT::wordOf));
    }

    private static String columnOf(Field field) {
        Column column = field.getAnnotation(Column.class);
        return column == null || column.name().isEmpty() ? field.getName() : column.name();
    }

    private static Set<String> wordsOf(Class<?> enumType) {
        return Stream.of(enumType.getEnumConstants())
                .map(constant -> wordOf((Enum<?>) constant))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static String wordOf(Enum<?> constant) {
        Class<?> enumType = constant.getDeclaringClass();
        Field word = Stream.of(enumType.getDeclaredFields())
                .filter(field -> field.isAnnotationPresent(EnumeratedValue.class))
                .findFirst()
                .orElseThrow(() -> new AssertionError(enumType + " does not name its words in the database"));
        return (String) ReflectionTestUtils.getField(constant, word.getName());
    }

    // The checks of this column alone: a check of several columns says which words go together, not which exist.
    private static Set<String> wordsAllowedIn(String table, String column) {
        List<String> checks = asOwner().queryForList("""
                SELECT pg_get_constraintdef(c.oid)
                  FROM pg_constraint c
                  JOIN pg_attribute a ON a.attrelid = c.conrelid AND c.conkey = ARRAY[a.attnum]
                 WHERE c.contype = 'c' AND c.conrelid = ?::regclass AND a.attname = ?
                """, String.class, table, column);
        return checks.stream()
                .flatMap(check -> WORD.matcher(check).results())
                .map(word -> word.group(1))
                .collect(Collectors.toCollection(TreeSet::new));
    }
}
