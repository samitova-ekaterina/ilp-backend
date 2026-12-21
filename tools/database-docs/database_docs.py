"""Draws the schema of the database and writes the generated sections of its data dictionary; see README.md."""

import argparse
import re
import subprocess
import sys
from pathlib import Path

import psycopg2

SCHEMAS = ["core", "stats"]

# A title must match its block in "Tables by block" of the dictionary: the tables of the block are read there.
BLOCKS = [
    ("reference", "Reference data", "#FFF2CC"),
    ("users", "Users and access", "#DAE8FC"),
    ("materials", "Materials and parsing", "#D5E8D4"),
    ("lessons", "Lessons and homework", "#E1D5E7"),
    ("practice", "Practice and revision", "#F8CECC"),
    ("history", "History and level", "#FFE6CC"),
    ("adaptation", "Adaptation", "#D0E0E3"),
    ("competitions", "Competitions", "#EAD1DC"),
    ("statistics", "Anonymous statistics (schema stats)", "#E6E6E6"),
]

# Each drawing has values of its own, so that one of them can be changed without moving the others.
LAYOUT = {
    "overview": (0.7, 0.5),
    "reference": (1.0, 0.3),
    "users": (1.0, 0.3),
    "materials": (1.0, 0.3),
    "lessons": (1.0, 0.3),
    "practice": (1.0, 0.3),
    "history": (1.0, 0.3),
    "adaptation": (1.0, 0.3),
    "competitions": (1.0, 0.3),
    "statistics": (1.0, 0.3),
}

TYPES = {"timestamp with time zone": "timestamptz"}

ON_DELETE = {"a": "NO ACTION", "r": "RESTRICT", "c": "CASCADE", "n": "SET NULL", "d": "SET DEFAULT"}

READING_ROLE = "ilp_read"
WRITING_ROLE = "ilp_write"


class Refusal(Exception):
    """A state of the database or of the documentation in which the program writes nothing."""


class Catalogue:
    """The columns and the keys of the tables, for the drawings."""

    def __init__(self, cur):
        cur.execute(
            """SELECT c.relname, a.attname, format_type(a.atttypid, a.atttypmod), a.attnotnull
                 FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid
                 JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ANY(%s) AND c.relkind = 'r' AND a.attnum > 0 AND NOT a.attisdropped
                ORDER BY c.relname, a.attnum""",
            (SCHEMAS,),
        )
        self.columns = cur.fetchall()
        cur.execute(
            """SELECT c.relname, a.attname FROM pg_constraint o JOIN pg_class c ON c.oid = o.conrelid
                 JOIN pg_namespace n ON n.oid = c.relnamespace
                 JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = ANY(o.conkey)
                WHERE n.nspname = ANY(%s) AND o.contype = 'p'""",
            (SCHEMAS,),
        )
        self.primary = set(cur.fetchall())
        cur.execute(
            """SELECT c.relname,
                      (SELECT array_agg(a.attname ORDER BY k.ord)
                         FROM unnest(o.conkey) WITH ORDINALITY k(attnum, ord)
                         JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = k.attnum),
                      r.relname
                 FROM pg_constraint o JOIN pg_class c ON c.oid = o.conrelid
                 JOIN pg_namespace n ON n.oid = c.relnamespace JOIN pg_class r ON r.oid = o.confrelid
                WHERE n.nspname = ANY(%s) AND o.contype = 'f'
                ORDER BY c.relname, o.conname""",
            (SCHEMAS,),
        )
        self.foreign = cur.fetchall()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True, help="libpq connection string; the password from PGPASSWORD")
    parser.add_argument("--docs", required=True, help="the folder of the database documentation")
    args = parser.parse_args()
    try:
        connection = psycopg2.connect(args.database)
        try:
            run(connection.cursor(), Path(args.docs))
        finally:
            connection.close()
    except Refusal as refusal:
        print("database_docs: " + str(refusal), file=sys.stderr)
        sys.exit(1)


def run(cur, docs):
    dictionary_file = docs / "data-dictionary.md"
    dictionary, newline = read(dictionary_file)
    blocks = blocks_of(dictionary)
    tables = schemas_of_tables(cur)
    check_blocks(blocks, tables, dictionary)
    # Everything is built before anything is written: a refusal on the way leaves the folder as it was.
    drawn = {title: blocks[title] for _, title, _ in BLOCKS}
    catalogue = Catalogue(cur)
    drawings = {"overview": render(overview_dot(catalogue, drawn))}
    for key, _, _ in BLOCKS:
        drawings[key] = render(block_dot(catalogue, drawn, key))
    new_dictionary, changes = dictionary_text(cur, dictionary, blocks, tables)
    print("Graphviz: " + dot_version())
    print("Database: " + one(cur, "SELECT version()"))
    print()
    print("Drawings in %s:" % (docs / "img"))
    for key, svg in drawings.items():
        name = "schema-%s.svg" % key
        print("  %-26s%s" % (name, write_drawing(docs / "img" / name, svg)))
    print()
    if new_dictionary == dictionary:
        print("Data dictionary %s: unchanged" % dictionary_file)
    else:
        dictionary_file.write_bytes(new_dictionary.replace("\n", newline).encode("utf-8"))
        report = "written (sections changed %d, added %d, removed %d)" % changes
        print("Data dictionary %s: %s" % (dictionary_file, report))
    print()
    print("Counts quoted in the documentation:")
    for label, value in counts(cur, blocks, tables):
        # Two spaces at least between a label and its number: a paste reads the numbers by them.
        print("  %s%s%s" % (label, " " * max(2, 58 - len(label)), value))


def read(path):
    if not path.exists():
        raise Refusal("%s not found: --docs must name the folder of the database documentation" % path)
    text = path.read_bytes().decode("utf-8")
    # Written back with the line ends it had, so that a run which changes nothing leaves the file as it was.
    newline = "\r\n" if "\r\n" in text else "\n"
    return text.replace("\r\n", "\n"), newline


def one(cur, sql, parameters=None):
    cur.execute(sql, parameters)
    return cur.fetchone()[0]


def blocks_of(dictionary):
    table = re.search(r"(?ms)^## Tables by block\n\n\| Block \| Tables \|\n\|---\|---\|\n(.*?)(?:\n\n|\Z)", dictionary)
    if not table:
        raise Refusal('the table "Tables by block" is not found in data-dictionary.md')
    blocks = {}
    for row in table.group(1).split("\n"):
        cells = re.fullmatch(r"\| \[(.+?)\]\(#[^)]*\) \| (.*) \|", row)
        if not cells:
            raise Refusal('a row of "Tables by block" is not like | [Block](#anchor) | `table`, ... |: ' + row)
        blocks[cells.group(1)] = re.findall(r"`([a-z_]+)`", cells.group(2))
    return blocks


def schemas_of_tables(cur):
    cur.execute(
        """SELECT c.relname, n.nspname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = ANY(%s) AND c.relkind = 'r' ORDER BY 1""",
        (SCHEMAS,),
    )
    return dict(cur.fetchall())


def check_blocks(blocks, tables, dictionary):
    listed = [table for names in blocks.values() for table in names]
    twice = sorted({table for table in listed if listed.count(table) > 1})
    if twice:
        raise Refusal('a table stands in two blocks of "Tables by block": ' + ", ".join(twice))
    missing = sorted(set(tables) - set(listed))
    if missing:
        raise Refusal('add each of these tables to one block of "Tables by block" in data-dictionary.md: '
                      + ", ".join(missing))
    unknown = sorted(set(listed) - set(tables))
    if unknown:
        raise Refusal('"Tables by block" names tables the database does not have: ' + ", ".join(unknown))
    absent = [title for _, title, _ in BLOCKS if title not in blocks]
    if absent:
        raise Refusal('blocks of the drawings missing in "Tables by block": ' + ", ".join(absent))
    headless = [title for title in blocks if not re.search(r"(?m)^## " + re.escape(title) + "$", dictionary)]
    if headless:
        raise Refusal("data-dictionary.md has no heading of the block: " + ", ".join(headless))


def dot_version():
    result = subprocess.run(["dot", "-V"], capture_output=True, text=True)
    if result.returncode != 0:
        raise Refusal("Graphviz does not answer: " + result.stderr.strip())
    return result.stderr.strip()


def block_dot(catalogue, drawn, key):
    colour = {table: col.lower() for _, title, col in BLOCKS for table in drawn[title]}
    title = [t for k, t, _ in BLOCKS if k == key][0]
    mine = set(drawn[title])
    foreign_columns = {(table, column) for table, columns, _ in catalogue.foreign for column in columns}
    edges = {}
    for table, columns, target in catalogue.foreign:
        # A reference to the same table is shown by its column only: an arrow back into the same box tells nothing.
        if table == target:
            continue
        if table in mine or target in mine:
            label = "+".join(columns) if len(columns) > 1 else re.sub(r"_id$", "", columns[0])
            edges.setdefault((table, target), []).append(label)
    ranksep, nodesep = LAYOUT[key]
    out = [
        "digraph g {",
        "  graph [rankdir=LR, ranksep=%s, nodesep=%s];" % (ranksep, nodesep),
        '  node [shape=plain, fontname="Helvetica"];',
        '  edge [color="#555555", fontname="Helvetica", fontsize=8, arrowsize=0.7];',
    ]
    for table in sorted(mine | {table for edge in edges for table in edge}):
        if table not in colour:
            raise Refusal("the table %s is connected to the block %s but stands in no drawn block" % (table, title))
        rows = '<TR><TD BGCOLOR="%s"><B>%s</B></TD></TR>' % (colour[table], table)
        if table in mine:
            for owner, column, kind, not_null in catalogue.columns:
                if owner == table:
                    mark = "PK " if (table, column) in catalogue.primary else ""
                    mark = mark or ("FK " if (table, column) in foreign_columns else "")
                    rows += '<TR><TD ALIGN="LEFT"><FONT POINT-SIZE="9">%s%s%s : %s</FONT></TD></TR>' % (
                        mark, column, "" if not_null else " ?", TYPES.get(kind, kind))
        out.append('  %s [label=<<TABLE BORDER="1" CELLBORDER="0" CELLSPACING="0" CELLPADDING="3" BGCOLOR="white">'
                   "%s</TABLE>>];" % (table, rows))
    for (table, target), labels in edges.items():
        out.append('  %s -> %s [label="%s"];' % (table, target, ", ".join(labels)))
    out.append("}")
    return "\n".join(out) + "\n"


def overview_dot(catalogue, drawn):
    block_of = {table: key for key, title, _ in BLOCKS for table in drawn[title]}
    between = {}
    for table, _, target in catalogue.foreign:
        if table in block_of and target in block_of and block_of[table] != block_of[target]:
            pair = (block_of[table], block_of[target])
            between[pair] = between.get(pair, 0) + 1
    ranksep, nodesep = LAYOUT["overview"]
    out = [
        "digraph g {",
        "  graph [ranksep=%s, nodesep=%s];" % (ranksep, nodesep),
        '  node [shape=plain, fontname="Helvetica"];',
        '  edge [fontname="Helvetica", fontsize=11, arrowsize=0.8];',
    ]
    for key, title, col in BLOCKS:
        names = drawn[title]
        count, half = len(names), (len(names) + 1) // 2
        head = '<B>%s</B><BR/><FONT POINT-SIZE="10">%d table%s</FONT>' % (title, count, "" if count == 1 else "s")
        # Up to five tables stand in one column; a longer list is split in two, so that the box stays low.
        if count <= 5:
            rows = '<TR><TD BGCOLOR="%s">%s</TD></TR>' % (col.lower(), head)
            rows += "".join('<TR><TD ALIGN="LEFT"><FONT POINT-SIZE="11">%s</FONT></TD></TR>' % name for name in names)
        else:
            rows = '<TR><TD COLSPAN="2" BGCOLOR="%s">%s</TD></TR>' % (col.lower(), head)
            for i in range(half):
                right = names[half + i] if half + i < count else " "
                rows += ('<TR><TD ALIGN="LEFT"><FONT POINT-SIZE="11">%s</FONT></TD>'
                         '<TD ALIGN="LEFT"><FONT POINT-SIZE="11">%s</FONT></TD></TR>' % (names[i], right))
        out.append('  %s [label=<<TABLE BORDER="1" CELLBORDER="0" CELLSPACING="0" CELLPADDING="5" BGCOLOR="white">'
                   "%s</TABLE>>];" % (key, rows))
    for source, target in sorted(between):
        number = between[(source, target)]
        # Arrows to the reference data are light, so that the main structure stays visible.
        if target == "reference":
            out.append('  %s -> %s [label=" %d", color="#bbbbbb", fontcolor="#999999"];' % (source, target, number))
        else:
            out.append('  %s -> %s [label=" %d", color="#555555", penwidth=1.3];' % (source, target, number))
    out.append("}")
    return "\n".join(out) + "\n"


def render(dot):
    result = subprocess.run(["dot", "-Tsvg"], input=dot, capture_output=True, text=True)
    if result.returncode != 0:
        raise Refusal("Graphviz refused a drawing: " + result.stderr.strip())
    return result.stdout


def write_drawing(path, svg):
    newline = "\n"
    if path.exists():
        old = path.read_bytes().decode("utf-8")
        if comparable(old) == svg:
            return "unchanged"
        newline = "\r\n" if "\r\n" in old else "\n"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(svg.replace("\n", newline).encode("utf-8"))
    return "written"


def comparable(svg):
    # A provenance record (C2PA) added by a tool that saved the file is not a part of what Graphviz drew.
    svg = svg.replace("\r\n", "\n").replace(' xmlns:c2pa="http://c2pa.org/manifest"', "")
    return re.sub(r"<metadata>.*?</metadata>", "", svg, flags=re.S)


def dictionary_text(cur, dictionary, blocks, tables):
    parts = re.split(r"(?m)^(?=## )", dictionary)
    result = [parts[0]]
    changed = added = removed = 0
    for part in parts[1:]:
        title = part[3 : part.index("\n")]
        if title in blocks:
            pieces = re.split(r"(?m)^(?=### )", part)
            old = {piece.split("\n", 1)[0][4:]: piece.rstrip("\n") + "\n" for piece in pieces[1:]}
            names = ["%s.%s" % (tables[table], table) for table in blocks[title]]
            sections = [section(cur, tables[table], table) for table in blocks[title]]
            added += sum(1 for name in names if name not in old)
            changed += sum(1 for name, text in zip(names, sections) if name in old and old[name] != text)
            removed += len(set(old) - set(names))
            part = pieces[0].rstrip("\n") + "\n\n" + "\n".join(sections) + "\n"
        result.append(part)
    return "".join(result).rstrip("\n") + "\n", (changed, added, removed)


def section(cur, schema, table):
    cur.execute(
        """SELECT c.oid, coalesce(obj_description(c.oid, 'pg_class'), '') FROM pg_class c
             JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = %s AND c.relname = %s""",
        (schema, table),
    )
    oid, comment = cur.fetchone()
    cur.execute(
        """SELECT a.attname, format_type(a.atttypid, a.atttypmod), a.attnotnull, a.attidentity::text,
                  coalesce(pg_get_expr(d.adbin, d.adrelid), ''), coalesce(col_description(a.attrelid, a.attnum), ''),
                  a.attnum
             FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
            WHERE a.attrelid = %s AND a.attnum > 0 AND NOT a.attisdropped ORDER BY a.attnum""",
        (oid,),
    )
    columns = cur.fetchall()
    cur.execute(
        """SELECT o.conname, o.contype::text, pg_get_constraintdef(o.oid), o.conkey::int[],
                  coalesce((SELECT n.nspname || '.' || r.relname FROM pg_class r
                             JOIN pg_namespace n ON n.oid = r.relnamespace WHERE r.oid = o.confrelid), ''),
                  o.confdeltype::text
             FROM pg_constraint o WHERE o.conrelid = %s ORDER BY o.conname""",
        (oid,),
    )
    constraints = cur.fetchall()
    cur.execute(
        """SELECT c.relname, i.indisunique, pg_get_indexdef(i.indexrelid),
                  coalesce(pg_get_expr(i.indpred, i.indrelid), '')
             FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
            WHERE i.indrelid = %s AND NOT EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conindid = i.indexrelid)
            ORDER BY c.relname""",
        (oid,),
    )
    indexes = cur.fetchall()
    out = ["### %s.%s" % (schema, table), "", comment, ""]
    out += ["| Column | Type | Null | Key | Description |", "|---|---|---|---|---|"]
    for name, kind, not_null, identity, default, description, number in columns:
        kind += (", identity" if identity else "") + (", default `%s`" % default if default else "")
        keys = ["PK" for _, ct, _, key, _, _ in constraints if ct == "p" and number in key]
        for _, ct, _, key, target, action in constraints:
            if ct == "f" and number in key and len(key) > 1:
                # A column of a key of several columns does not decide alone; the whole key is in the list below.
                keys.append("FK part → `%s`" % target)
            elif ct == "f" and number in key:
                keys.append("FK → `%s`, on delete %s" % (target, ON_DELETE[action]))
        keys += ["UQ" for _, ct, _, key, _, _ in constraints if ct == "u" and key == [number]]
        null = "no" if not_null else "yes"
        out.append("| `%s` | %s | %s | %s | %s |" % (name, kind, null, "; ".join(keys), description))
    out += ["", "Constraints:", ""]
    for kind in "pufc":
        out += ["- `%s`: `%s`" % (name, definition) for name, ct, definition, _, _, _ in constraints if ct == kind]
    if indexes:
        out += ["", "Indexes besides those behind the constraints:", ""]
        for name, unique, definition, predicate in indexes:
            if predicate:
                definition = definition[: definition.rindex(" WHERE ")]
            method, columns_of_index = re.search(r" USING (\w+) (\(.*\))$", definition).groups()
            shown = columns_of_index if method == "btree" else method + " " + columns_of_index
            where = " WHERE " + predicate if predicate else ""
            out.append("- `%s`%s: `%s%s`" % (name, " (unique)" if unique else "", shown, where))
    return "\n".join(out) + "\n"


def counts(cur, blocks, tables):
    reference = blocks["Reference data"]
    found = []

    def add(label, sql, parameters=(SCHEMAS,)):
        found.append((label, one(cur, sql, parameters)))

    found.append(("tables", len(tables)))
    for schema in SCHEMAS:
        found.append(("tables in " + schema, sum(1 for owner in tables.values() if owner == schema)))
    drawn = [title for _, title, _ in BLOCKS]
    found.append(("tables in the drawn blocks", sum(len(blocks[title]) for title in drawn)))
    found += [("tables in block " + title, len(blocks[title])) for title in drawn]
    columns = """SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid
                   JOIN pg_namespace n ON n.oid = c.relnamespace
                  WHERE n.nspname = ANY(%s) AND c.relkind = 'r' AND a.attnum > 0 AND NOT a.attisdropped"""
    add("columns", columns)
    add("columns that do not accept an empty value", columns + " AND a.attnotnull")
    constraints = """SELECT count(*) FROM pg_constraint o JOIN pg_namespace n ON n.oid = o.connamespace
                      WHERE n.nspname = ANY(%s)"""
    add("primary keys", constraints + " AND o.contype = 'p'")
    add("foreign keys", constraints + " AND o.contype = 'f'")
    for code, action in [("c", "CASCADE"), ("r", "RESTRICT"), ("n", "SET NULL"), ("a", "NO ACTION")]:
        add("foreign keys on delete " + action, constraints + " AND o.contype = 'f' AND o.confdeltype = '" + code + "'")
    # An index serves a foreign key when it begins with the first column of the key.
    cur.execute(
        """SELECT r.relname,
                  EXISTS (SELECT 1 FROM pg_index i
                            JOIN pg_constraint k ON k.conindid = i.indexrelid AND k.contype IN ('p', 'u')
                           WHERE i.indrelid = o.conrelid AND i.indkey[0] = o.conkey[1]),
                  EXISTS (SELECT 1 FROM pg_index i JOIN pg_class x ON x.oid = i.indexrelid
                           WHERE i.indrelid = o.conrelid AND x.relname LIKE 'ix\\_%%' AND i.indkey[0] = o.conkey[1]),
                  EXISTS (SELECT 1 FROM pg_index i WHERE i.indrelid = o.conrelid AND i.indkey[0] = o.conkey[1])
             FROM pg_constraint o JOIN pg_namespace n ON n.oid = o.connamespace JOIN pg_class r ON r.oid = o.confrelid
            WHERE n.nspname = ANY(%s) AND o.contype = 'f'""",
        (SCHEMAS,),
    )
    keys = cur.fetchall()
    found.append(("foreign keys served by a primary or unique key", sum(1 for _, key, _, _ in keys if key)))
    found.append(("foreign keys served by an ix_ index", sum(1 for _, key, ix, _ in keys if ix and not key)))
    other = sum(1 for _, key, ix, any_index in keys if any_index and not key and not ix)
    found.append(("foreign keys served by another index", other))
    unserved = [target for target, _, _, any_index in keys if not any_index]
    found.append(("foreign keys to reference tables without an index", sum(1 for t in unserved if t in reference)))
    found.append(("foreign keys to working tables without an index", sum(1 for t in unserved if t not in reference)))
    add("unique constraints", constraints + " AND o.contype = 'u'")
    indexes = """SELECT count(*) FROM pg_index i JOIN pg_class x ON x.oid = i.indexrelid
                   JOIN pg_class c ON c.oid = i.indrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                  WHERE n.nspname = ANY(%s) AND c.relkind = 'r'"""
    besides = indexes + """ AND i.indisunique
                           AND NOT EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conindid = i.indexrelid)"""
    add("unique indexes besides the constraints", besides)
    add("partial unique indexes", besides + " AND i.indpred IS NOT NULL")
    add("ix_ indexes", indexes + " AND x.relname LIKE 'ix\\_%%'")
    add("check constraints", constraints + " AND o.contype = 'c'")
    relations = """SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = ANY(%s)"""
    add("views", relations + " AND c.relkind = 'v'")
    add("materialized views", relations + " AND c.relkind = 'm'")
    routines = "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE n.nspname = ANY(%s)"
    add("functions", routines + " AND p.prokind = 'f'")
    add("procedures", routines + " AND p.prokind = 'p'")
    add("triggers", """SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
                         JOIN pg_namespace n ON n.oid = c.relnamespace
                        WHERE n.nspname = ANY(%s) AND NOT t.tgisinternal""")
    if one(cur, "SELECT to_regclass('public.databasechangelog') IS NOT NULL"):
        cur.execute("SELECT filename, coalesce(contexts, '') FROM public.databasechangelog")
        changesets = cur.fetchall()
        files = sorted({name for name, _ in changesets if re.search(r"/\d{4}_[^/]*\.sql$", name)})
        found.append(("migration files", len(files)))
        found.append(("last migration", re.search(r"/(\d{4})_[^/]*$", files[-1]).group(1) if files else "none"))
        found.append(("changesets", len(changesets)))
        found.append(("changesets with test data", sum(1 for _, contexts in changesets if contexts == "test")))
    rows = {table: one(cur, 'SELECT count(*) FROM "%s"."%s"' % (schema, table)) for table, schema in tables.items()}
    found.append(("tables with rows", sum(1 for number in rows.values() if number > 0)))
    found.append(("rows in the reference tables", sum(rows[table] for table in reference)))
    found.append(("rows in the other tables", sum(number for table, number in rows.items() if table not in reference)))
    if one(cur, "SELECT count(*) FROM pg_roles WHERE rolname IN (%s, %s)", (READING_ROLE, WRITING_ROLE)) == 2:
        cur.execute(
            """SELECT has_table_privilege(%s, c.oid, 'SELECT'),
                      EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attnum > 0
                                 AND NOT a.attisdropped AND has_column_privilege(%s, c.oid, a.attnum, 'SELECT')),
                      has_table_privilege(%s, c.oid, 'INSERT') AND has_table_privilege(%s, c.oid, 'UPDATE')
                        AND has_table_privilege(%s, c.oid, 'DELETE')
                 FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ANY(%s) AND c.relkind = 'r'""",
            (READING_ROLE, READING_ROLE, WRITING_ROLE, WRITING_ROLE, WRITING_ROLE, SCHEMAS),
        )
        rights = cur.fetchall()
        found.append(("tables the reading role reads in full", sum(1 for full, _, _ in rights if full)))
        found.append(("tables it reads without some columns", sum(1 for full, some, _ in rights if some and not full)))
        found.append(("tables it does not read", sum(1 for full, some, _ in rights if not some and not full)))
        found.append(("tables the writing role changes in full", sum(1 for _, _, change in rights if change)))
    return found


if __name__ == "__main__":
    main()
