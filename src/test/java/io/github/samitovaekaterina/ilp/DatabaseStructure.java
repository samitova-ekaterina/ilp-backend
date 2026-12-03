package io.github.samitovaekaterina.ilp;

import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** What a database is made of, as lines of text: two databases with equal lines have the same structure. */
final class DatabaseStructure {

    // Columns, tables, views and sequences with their comments, constraints, indexes, routines, triggers, rights.
    private static final String LINES = """
            WITH own AS (
                SELECT oid, nspname
                  FROM pg_namespace
                 WHERE nspname NOT LIKE 'pg\\_%' AND nspname <> 'information_schema'
            )
            SELECT line FROM (
                SELECT 'column ' || n.nspname || '.' || c.relname || '.' || a.attname || ' '
                           || format_type(a.atttypid, a.atttypmod)
                           || CASE WHEN a.attnotnull THEN ' not null' ELSE '' END
                           || coalesce(' default ' || pg_get_expr(d.adbin, d.adrelid), '')
                           || CASE WHEN a.attidentity <> '' THEN ' identity ' || a.attidentity::text ELSE '' END
                           || coalesce(' -- ' || col_description(c.oid, a.attnum), '') AS line
                  FROM pg_attribute a
                  JOIN pg_class c ON c.oid = a.attrelid
                  JOIN own n ON n.oid = c.relnamespace
                  LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
                 WHERE a.attnum > 0 AND NOT a.attisdropped AND c.relkind IN ('r', 'p', 'v', 'm')
                UNION ALL
                SELECT 'relation ' || n.nspname || '.' || c.relname || ' ' || c.relkind::text
                           || coalesce(' -- ' || obj_description(c.oid, 'pg_class'), '')
                  FROM pg_class c
                  JOIN own n ON n.oid = c.relnamespace
                 WHERE c.relkind IN ('r', 'p', 'v', 'm', 'S')
                UNION ALL
                SELECT 'constraint ' || n.nspname || '.' || coalesce(c.relname, t.typname) || ' ' || o.conname || ' '
                           || pg_get_constraintdef(o.oid)
                  FROM pg_constraint o
                  JOIN own n ON n.oid = o.connamespace
                  LEFT JOIN pg_class c ON c.oid = o.conrelid
                  LEFT JOIN pg_type t ON t.oid = o.contypid
                UNION ALL
                SELECT 'index ' || i.indexdef
                  FROM pg_indexes i
                  JOIN own n ON n.nspname = i.schemaname
                UNION ALL
                SELECT 'view ' || v.schemaname || '.' || v.viewname || ' ' || v.definition
                  FROM pg_views v
                  JOIN own n ON n.nspname = v.schemaname
                UNION ALL
                SELECT 'routine ' || p.oid::regprocedure || ' '
                           || md5(regexp_replace(pg_get_functiondef(p.oid), '\\s+', ' ', 'g'))
                  FROM pg_proc p
                  JOIN own n ON n.oid = p.pronamespace
                 WHERE p.prokind IN ('f', 'p')
                UNION ALL
                SELECT 'trigger ' || n.nspname || '.' || c.relname || ' ' || pg_get_triggerdef(t.oid)
                  FROM pg_trigger t
                  JOIN pg_class c ON c.oid = t.tgrelid
                  JOIN own n ON n.oid = c.relnamespace
                 WHERE NOT t.tgisinternal
                UNION ALL
                SELECT 'type ' || n.nspname || '.' || t.typname || ' ' || t.typtype::text
                           || coalesce(' ' || (SELECT string_agg(e.enumlabel, ',' ORDER BY e.enumsortorder)
                                                 FROM pg_enum e
                                                WHERE e.enumtypid = t.oid), '')
                  FROM pg_type t
                  JOIN own n ON n.oid = t.typnamespace
                 WHERE t.typtype IN ('e', 'd')
                UNION ALL
                SELECT 'right ' || n.nspname || '.' || c.relname || ' ' || coalesce(r.rolname, 'PUBLIC') || ' '
                           || a.privilege_type
                  FROM pg_class c
                  JOIN own n ON n.oid = c.relnamespace
                  CROSS JOIN LATERAL aclexplode(c.relacl) a
                  LEFT JOIN pg_roles r ON r.oid = a.grantee
            ) AS structure
            ORDER BY line
            """;

    private DatabaseStructure() {}

    static List<String> of(DataSource database) {
        return new JdbcTemplate(database).queryForList(LINES, String.class);
    }
}
