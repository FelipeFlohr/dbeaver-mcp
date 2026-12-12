# Adding a database to DBeaver MCP

PostgreSQL, Oracle and Firebird work out of the box. Any other database with a JDBC driver works once you give
DBeaver MCP a **dialect**: a `dialect.groovy` script that says what "read-only" means for that database. You write it
once, drop it in a folder, and it applies to every DBeaver connection of that database type. No rebuild, no release.

Two complete examples, compiled and run against real databases by the build, ship in `examples/databases/`:

- [`examples/databases/mysql/dialect.groovy`](../examples/databases/mysql/dialect.groovy): forbidden functions,
  error classification and a driver-specific value conversion.
- [`examples/databases/sqlite/dialect.groovy`](../examples/databases/sqlite/dialect.groovy): a forced driver setting
  that opens the database file read-only.

Copy one into the right folder (next section), adjust it, and you are done.

## 1. Where the script goes

Scripts live in the `databases/` folder of the DBeaver MCP installation (next to `bin/`), never in the folder your AI
tool runs in:

```
dbeaver-mcp/
  databases/
    <provider>/                 used for every driver of that provider
      dialect.groovy
      *.jar                     optional: driver jars (section 6)
    <provider>/<driver>/        used only for that driver; wins over <provider>/
      dialect.groovy
      *.jar
```

- `<provider>/<driver>/` is looked up first. When it does not exist, `<provider>/` is used.
- **Only one folder is used, whole.** When `<provider>/<driver>/` exists, `<provider>/` is ignored for that driver,
  even if the driver folder holds only jars and the script sits in the provider folder. Put a driver's script and jars
  in the same folder. This matters most for PostgreSQL, Oracle and Firebird: a jar dropped in
  `databases/postgresql/postgres-jdbc/` makes a `databases/postgresql/dialect.groovy` stop applying to that driver.
- **`generic` always needs the driver folder.** DBeaver's `generic` provider covers dozens of unrelated databases
  (SQLite, DuckDB, H2...), so `databases/generic/dialect.groovy` would apply to all of them. DBeaver MCP ignores a
  script placed there and logs a warning; use `databases/generic/<driver>/dialect.groovy`.
- Within that folder the script and the jars are optional: it may hold only a script, only jars, or both.
- A changed script is picked up on the next call; no restart needed.

## 2. Finding the provider and the driver

Ask your AI tool to list the connections. `list_available_connections` shows each connection's `provider` and
`driver`, exactly as DBeaver stores them:

```json
{ "name": "shop", "provider": "mysql", "driver": "mysql8", "available": false,
  "unavailableReason": "NO_DIALECT", "detail": "no dialect for mysql/mysql8; create databases/mysql/dialect.groovy" }
```

For a `generic` connection, the detail names the driver folder, for example `databases/generic/sqlite_jdbc/dialect.groovy`.

## 3. The smallest script

```groovy
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

class MyDatabaseDialect extends GenericDialectScript {
}

new MyDatabaseDialect()
```

The script must end by returning an instance of a class that extends `GenericDialectScript`. This one makes the
connection available with only the protections every database gets:

- the lexical guard (one statement, starting with `SELECT`, `WITH`, `EXPLAIN`, `SHOW` or `VALUES`);
- the syntax guard (no writes, no locking clauses, no transaction control). A statement the SQL parser cannot read is
  rejected (`rejectedBy: SYNTAX`), so vendor syntax the parser does not know is refused; a script cannot relax this;
- the JDBC read-only flag, the rollback after every statement, the timeout and the row limit.

The JDBC read-only flag is a hint: some drivers ignore it. **Making the database refuse writes is the script's job**,
and it is your responsibility: the methods below are how you do it. Whatever the script does, connect with a database
user that can only `SELECT`.

The driver's class name comes from DBeaver's driver definition; the script does not declare it.

## 4. What a script can override

Each method has a safe default; override only what your database needs. The parameter and return types are those of
`dev.felipeflohr.dbpeek.api.Dialect`, except `tunnelUrl`, which comes from `GenericDialectScript`.

### `forbiddenFunctions()`: functions the syntax guard rejects

Names are compared case-insensitively. List the functions that write, lock, read server files, call the network or
run SQL passed as a string. From the MySQL example:

```groovy
Set<String> forbiddenFunctions() {
    ['get_lock', 'release_lock', 'release_all_locks', 'load_file'] as Set
}
```

### `connectionProperties()`: driver settings that make the database itself read-only

These properties are applied on top of the ones configured in DBeaver, and win over them. This is the strongest thing a
script can do: when the driver or the server enforces read-only, a statement that slips past the guards still fails.
From the SQLite example (`open_mode=1` opens the database file read-only):

```groovy
Map<String, String> connectionProperties() {
    ['open_mode': '1']
}
```

When you need to combine with what DBeaver sends (for example to append to an `options` string), override
`Map<String, String> connectionProperties(Map<String, String> requested)` instead; `requested` holds DBeaver's
properties for the connection.

### `beginReadOnlyTransaction(Connection)`: SQL that starts each read-only transaction

Runs at the start of every statement's transaction. Use it when the database has a read-only transaction statement
that the driver does not send on its own. The official Oracle dialect does exactly this (with
`import java.sql.Connection` at the top of the script):

```groovy
void beginReadOnlyTransaction(Connection connection) {
    connection.createStatement().withCloseable { it.execute('SET TRANSACTION READ ONLY') }
}
```

### `normalizeValue(Object, Column, Connection)`: converting driver types to JSON-friendly values

Called for every value. Standard JDBC types arrive already converted: `Timestamp` as `LocalDateTime`, `Date` as
`LocalDate`, `Time` as `LocalTime`, `Clob` and `SQLXML` as `String`, `Blob` as `byte[]`; whatever the method returns
that is not a number, string, boolean, date or byte array is turned into a string. Return the value unchanged unless the driver returns something awkward. The script can use the
driver's own classes, because it is compiled with the driver's jars. From the MySQL example (a `YEAR` column arrives as
a date):

```groovy
Object normalizeValue(Object value, Column column, Connection connection) {
    if (connection instanceof JdbcConnection && column.typeName() == 'YEAR' && value instanceof LocalDate) {
        return value.year
    }
    value
}
```

### `classify(SQLException)`: telling the AI what went wrong

Return `UNKNOWN_IDENTIFIER` (missing table or column), `PERMISSION`, `TIMEOUT` or `OTHER` (the default), from
`dev.felipeflohr.dbpeek.api.ErrorKind`. A precise kind helps the AI fix its query instead of guessing. From the MySQL
example, by vendor error code:

```groovy
ErrorKind classify(SQLException exception) {
    int code = exception.errorCode
    if (code in UNKNOWN_IDENTIFIER_CODES) {
        return ErrorKind.UNKNOWN_IDENTIFIER
    }
    if (code in PERMISSION_CODES) {
        return ErrorKind.PERMISSION
    }
    code == QUERY_TIMEOUT_CODE ? ErrorKind.TIMEOUT : ErrorKind.OTHER
}
```

### `accepts(String jdbcUrl)`: refusing URLs the dialect is not meant for

Return `false` to refuse a connection whose URL this dialect should not handle; the query then fails with a connection
error instead of running with the wrong rules:

```groovy
boolean accepts(String jdbcUrl) {
    jdbcUrl.startsWith('jdbc:mysql:') || jdbcUrl.startsWith('jdbc:mariadb:')
}
```

### `tunnelUrl(String originalUrl, String localHost, int localPort)`: URLs DBeaver MCP cannot point at an SSH tunnel

For a connection behind an SSH tunnel, DBeaver MCP rewrites the JDBC URL to the tunnel's local address. When it cannot
(an unusual URL format, or a URL with several hosts), the connection is listed as `URL_UNRESOLVED`, unless the script
returns the rewritten URL:

```groovy
Optional<String> tunnelUrl(String originalUrl, String localHost, int localPort) {
    String rewritten = originalUrl.replaceFirst('//[^/;]+', "//${localHost}:${localPort}")
    rewritten == originalUrl ? Optional.empty() : Optional.of(rewritten)
}
```

Never return a URL that still points at the database's own address: DBeaver MCP would connect around the tunnel.
Return `Optional.empty()` (the default) when the URL cannot be rewritten; the connection then stays unavailable.

## 5. Replacing an official database

A `dialect.groovy` in `databases/postgresql/`, `databases/oracle/` or `databases/jaybird/` (Firebird; DBeaver's
`generic` Firebird drivers use `databases/generic/firebird_jaybird/` and `databases/generic/firebird_jaybird3/`) replaces the bundled dialect for those
connections; the server logs a warning when it happens.

**A replacing script starts from the generic defaults, not from the bundled dialect.** Every method it does not
override loses the bundled behavior: the forced read-only driver settings, the forbidden-function list, Oracle's
`SET TRANSACTION READ ONLY`. `official()` gives the bundled dialect, so delegate every method and change only what you
need. This one adds a function to PostgreSQL's forbidden list and keeps everything else:

```groovy
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
import dev.felipeflohr.dbpeek.api.Column
import dev.felipeflohr.dbpeek.api.Dialect
import dev.felipeflohr.dbpeek.api.ErrorKind

import java.sql.Connection
import java.sql.SQLException

class StricterPostgresDialect extends GenericDialectScript {

    boolean accepts(String url) {
        officialDialect().accepts(url)
    }

    Map<String, String> connectionProperties(Map<String, String> requested) {
        officialDialect().connectionProperties(requested)
    }

    void beginReadOnlyTransaction(Connection connection) {
        officialDialect().beginReadOnlyTransaction(connection)
    }

    Set<String> forbiddenFunctions() {
        officialDialect().forbiddenFunctions() + ['my_audit_log_write'] as Set
    }

    Object normalizeValue(Object value, Column column, Connection connection) {
        officialDialect().normalizeValue(value, column, connection)
    }

    ErrorKind classify(SQLException exception) {
        officialDialect().classify(exception)
    }

    private Dialect officialDialect() {
        official().orElseThrow()
    }
}

new StricterPostgresDialect()
```

The risk of a replacement is yours: the bundled dialects were tested against every supported version, and a script
that drops one of their protections silently weakens every connection of that database.

## 6. The driver

The jar comes from the first of:

1. **Jars in the database's folder** (`driverSource: OVERRIDE`). Put them next to `dialect.groovy`. This is how you
   force another driver version, including for PostgreSQL, Oracle and Firebird.
2. **The bundled driver**, for PostgreSQL, Oracle and Firebird (`EMBEDDED`).
3. **The driver DBeaver downloaded** (`DBEAVER`). Connect once from DBeaver so it downloads it; until then the
   connection is listed as `DRIVER_NOT_FOUND`.

Each driver gets its own class loader, so two versions of the same driver never clash.

## 7. When the script is wrong

A script that does not compile, throws while loading, or returns something that is not a dialect
makes its connections unavailable with `unavailableReason: SCRIPT_ERROR`, and `detail` holds the script's path and the
error with its line number. Other connections are not affected. Fix the file and list the connections again.

## 8. Trying your dialect

1. In DBeaver, create the connection, enable **Save password**, and connect once (so DBeaver downloads the driver).
   Better still, use a database user that can only `SELECT`.
2. Ask the AI tool to list the connections. Find yours, note `provider` and `driver`, and check `unavailableReason`.
3. Create `databases/<provider>/dialect.groovy` (or `databases/generic/<driver>/dialect.groovy`), starting from the
   smallest script or an example.
4. List again: the connection should be `available` with `dialect: SCRIPT`. If it says `SCRIPT_ERROR`, read `detail`.
5. Run a harmless query (`SELECT 1`, or the database's equivalent), then try what must fail: an `INSERT`, a function
   you forbade, a write hidden in a `WITH`. Every one should come back with `error.kind: REJECTED` or as a database
   error, never as success.
6. Check the forced settings: if your script sets `connectionProperties`, confirm that a write fails even when you
   connect outside DBeaver MCP with those same properties.

The official dialects pass an adversarial suite, `DialectContractTest` in `dbpeek-testkit`, against real databases.
Running it on a script is possible but not packaged yet: it needs a Java test project that evaluates the script with
DBeaver MCP's classes on the classpath, a `DatabaseFixture` for your database and an override of `driver()`. Until
then, steps 5 and 6 above are the check.
