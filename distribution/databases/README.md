# Databases

This folder adds databases to DBeaver MCP, or changes how a supported one is used, without a new release.

Each database lives in a folder named after the DBeaver provider and, optionally, the driver:

```
databases/
  <provider>/                 used for every driver of the provider
    dialect.groovy            optional: the read-only rules for this database
    *.jar                     optional: JDBC driver jars, used instead of DBeaver's
  <provider>/<driver>/        used only for that driver; wins over <provider>/
  generic/<driver>/           the "generic" provider always needs the driver folder
```

The provider and driver ids are the ones DBeaver stores in `data-sources.json` (`"provider"` and `"driver"`).
`list_available_connections` shows which dialect and driver every connection uses.

PostgreSQL, Oracle and Firebird work without anything here. Any other database needs a `dialect.groovy`.

Ready-made scripts for MySQL and SQLite are in the `examples/` folder next to this one: copy
`examples/databases/mysql/` to `databases/mysql/`, or `examples/databases/sqlite/` to
`databases/generic/sqlite_jdbc/`.

How to write your own: `docs/dialects.md` in the DBeaver MCP repository
(https://github.com/FelipeFlohr/dbeaver-mcp/blob/master/docs/dialects.md).
