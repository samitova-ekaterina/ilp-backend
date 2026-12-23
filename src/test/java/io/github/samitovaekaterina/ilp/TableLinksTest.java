package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.tableexample.module.model.LinkedTable;
import io.github.samitovaekaterina.tableexample.module.model.TableWithALinkForAKey;
import io.github.samitovaekaterina.tableexample.module.model.TableWithALinkInItsKey;
import io.github.samitovaekaterina.tableexample.module.persistence.StrayTable;
import jakarta.persistence.Entity;
import java.util.List;
import java.util.stream.Stream;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.engine.spi.CascadeStyles;
import org.hibernate.mapping.Collection;
import org.hibernate.mapping.Component;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.mapping.Property;
import org.hibernate.mapping.ToOne;
import org.hibernate.mapping.Value;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;

/** Asks Hibernate how it understood each link of the table classes, so a setting given in any way is seen. */
class TableLinksTest {

    private record Link(String name, Property property) {}

    @Test
    void aLinkIsReadOnlyWhenAskedForAndHasNoCascade() {
        List<Class<?>> tables = tableClasses();

        assertThat(linksOf(tables)).isNotEmpty();
        assertThat(faultsOf(tables)).isEmpty();
    }

    @Test
    void aLinkReadAtOnceAndACascadeAreNamedInWhateverWayTheyAreGiven() {
        List<Class<?>> tables =
                List.of(LinkedTable.class, TableWithALinkInItsKey.class, TableWithALinkForAKey.class, StrayTable.class);

        assertThat(faultsOf(tables))
                .containsExactlyInAnyOrder(
                        "LinkedTable.eagerWithoutAWord is read at once",
                        "LinkedTable.eagerOneToOne is read at once",
                        "LinkedTable.eagerList is read at once",
                        "LinkedTable.eagerByAJoin is read at once",
                        "LinkedTable.eagerBecauseARowMayBeMissing is read at once",
                        "LinkedTable.part.eagerInAPart is read at once",
                        "LinkedTable.parts.eagerInAPart is read at once",
                        "LinkedTable.eagerInASecondTable is read at once",
                        "TableWithALinkInItsKey.key.eagerInAPart is read at once",
                        "TableWithALinkForAKey.key.eagerKey is read at once",
                        "TableWithALinkForAKey.key.eagerKey has a cascade",
                        "LinkedTable.withACascade has a cascade",
                        "LinkedTable.withACascadeOfHibernate has a cascade",
                        "LinkedTable.withTheRemovalOfOrphans has a cascade");
    }

    private static List<String> faultsOf(List<Class<?>> tables) {
        return linksOf(tables).stream()
                .flatMap(link -> Stream.of(
                                isReadAtOnce(link.property().getValue()) ? " is read at once" : "",
                                link.property().getCascadeStyle() == CascadeStyles.NONE ? "" : " has a cascade")
                        .filter(fault -> !fault.isEmpty())
                        .map(fault -> link.name() + fault))
                .toList();
    }

    private static boolean isReadAtOnce(Value link) {
        return link instanceof ToOne one ? !one.isLazy() : !((Collection) link).isLazy();
    }

    private static List<Link> linksOf(List<Class<?>> tables) {
        // The database is named and not asked, so the test needs none.
        try (StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting(AvailableSettings.JAKARTA_HBM2DDL_DB_NAME, "PostgreSQL")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .build()) {
            MetadataSources sources = new MetadataSources(registry);
            tables.forEach(sources::addAnnotatedClass);
            return sources.buildMetadata().getEntityBindings().stream()
                    .flatMap(TableLinksTest::linksOf)
                    .toList();
        }
    }

    // Hibernate keeps the fields of the key apart from the rest of the row.
    private static Stream<Link> linksOf(PersistentClass table) {
        String name = table.getJpaEntityName();
        Stream<Link> inTheKey = table.getIdentifier() instanceof Component key
                ? linksAmong(name + ".key", key.getProperties())
                : Stream.empty();
        return Stream.concat(inTheKey, linksAmong(name, table.getProperties()));
    }

    private static Stream<Link> linksAmong(String owner, List<Property> properties) {
        return properties.stream().flatMap(property -> linksOf(owner + "." + property.getName(), property));
    }

    // A row may have parts, and a list may consist of them: a link inside a part is a link of the table too.
    private static Stream<Link> linksOf(String name, Property property) {
        Value value = property.getValue();
        Value whole = value instanceof Collection list ? list.getElement() : value;
        Stream<Link> inside = whole instanceof Component part ? linksAmong(name, part.getProperties()) : Stream.empty();
        boolean isLink = value instanceof ToOne || value instanceof Collection;
        return isLink ? Stream.concat(Stream.of(new Link(name, property)), inside) : inside;
    }

    private static List<Class<?>> tableClasses() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        return scanner.findCandidateComponents(TableLinksTest.class.getPackageName()).stream()
                .<Class<?>>map(table -> ClassUtils.resolveClassName(table.getBeanClassName(), null))
                .toList();
    }
}
