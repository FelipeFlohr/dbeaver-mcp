# DBeaver MCP rework — design

Date: 2026-12-12. Status: approved on 2026-12-12 (section 12 expanded at Felipe's request during approval).

Markers in this document:
- **(decided)**: decided by Felipe during the design conversation.
- **(design choice)**: proposed during the design and not contested, or decided here to close the document. Can be revisited.
- **(to verify)**: depends on a technical check before or during implementation.

## Code rules

- Everything committed to the repositories is in English: code, tests, docs, commit messages.
- No comments in code: no inline comments and no Javadoc in new or changed code.
- Follow Clean Code: small focused classes and methods, intention-revealing names, clean abstractions.
- Always import classes; never use fully-qualified class names inside code.
- Record components go one per line, indented, with `) {}` on its own line (see the format below).
- Every integration test uses Testcontainers (databases, SSH servers, everything that needs a server).

```java
public record DBeaverProject(
        String name,
        Path projectPath,
        Path dbeaverPath,
        List<Path> dataSourcesFiles,
        @Nullable Path credentialsFile
) {}
```

## 1. Intent

DBeaver MCP is an MCP server that lets AI assistants (Claude Code, Gemini CLI, Claude Desktop...) query, in read-only mode, the databases already configured in the user's DBeaver. It reads DBeaver's connections and credentials; the user configures nothing beyond that.

The current version (Spring Boot 4 + Spring AI 2.0 milestone, Gradle, Java 25) is written "in an old-fashioned way": each database is an implementation inside the core, adding a database requires a PR approved by the maintainer, and the project accumulated features that stray from the focus (JPA entity parser, HTTP server with multiple instances).

The rework has three motivations:

1. **Modularize the databases.** Postgres, Oracle and Firebird remain official. Any other database can be added by the community, on their own machine, with a script, without depending on the maintainer's approval. There are open PRs asking for new databases (MySQL); the goal is that this kind of contribution does not need to go through the core.
2. **Simplify.** Two tools, STDIO, nothing else.
3. **Lean on the libraries already extracted.** `dbpeek` (read-only execution with guards) and `dbeaver-config` (reading DBeaver's connections, credentials and drivers) already exist and are tested. The MCP becomes a thin shell over them.

## 2. Goals, non-goals and anti-goals

**Goals**
- Read-only queries on any DBeaver connection for which a dialect exists (official or script-based).
- Several SQL commands in a single call, to avoid round trips with the AI.
- Adding a new database = putting a Groovy script in a folder. No compiling, no PR.
- Full SSH: password, private key (with or without passphrase), SSH agent and jump servers.
- Distribution as a self-contained zip (Java included) for Windows, Linux and macOS.

**Non-goals (outside this rework)**
- HTTP server / multiple instances (removed).
- JPA entity parser (removed).
- Metadata tools (browsing schemas/tables without SQL). The agent discovers the structure with SQL.
- Skill for agents. Only the MCP.
- CLI.
- Native image (GraalVM).
- Saving large results to a file: left to the MCP client (Claude Code already does this above 25 thousand tokens / 50 thousand characters).
- Checking whether the database user has write permission **(decided: not doing it, neither in the listing nor in the query)**.
- List of forbidden words or phrases (`DROP SCHEMA`, etc.) **(decided: not doing it; see section 7)**.
- Open community PRs (#18 and #20): ignored. The rework does not start from them.

**Anti-goals (what would make the rework fail even if it works)**
- A connection executing something that modifies data because of a "generic" database whose read-only mode the MCP assumed worked. This is why there is no automatic fallback to a generic dialect (section 5.3).
- `list_connections` opening a database connection. With 100 configured connections, listing must not open 100 connections.
- A faulty script or driver bringing down the whole server.
- Loading scripts from the working directory (PWD) of the process, which is the project open in the AI client (section 9.1).

## 3. Constraints

- Java. Quarkus in JVM mode **(decided)**. No native image.
- STDIO transport only. Nothing may be written to stdout besides the MCP protocol; logs go to stderr (the `quarkus-mcp-server-stdio` extension already redirects the console log to stderr).
- Libraries: `dbpeek` (Java 17+, Maven, published on GitHub Packages) and `dbeaver-config` (Maven, GitHub Packages). GitHub Packages requires a GitHub token even to download public packages: CI and core contributors need to configure one. Whoever only writes Groovy scripts compiles nothing.
- The maintainer has no Mac: macOS support is validated only by CI and marked as experimental.

## 4. Approaches considered

**A. Three repositories, thin MCP (chosen by Felipe).** `dbpeek` receives the necessary changes (section 10) and a new release; `dbeaver-config` receives adjustments if needed; `dbeaver-mcp` is rewritten from scratch in Quarkus in the same repository and concentrates what is its own: Groovy scripts, driver resolution, SSH and the tools. Keeps the recently made separation and the reusable libraries. Cost: cross-cutting changes become releases in more than one repository, and the GitHub Packages token needed to compile.

**B. Monorepo.** The three things as modules of a single build. Atomic commit and no token, but it undoes the recent extraction, requires migrating history, CI and rulesets, and unifying Maven/Gradle.

**C. A + publishing to Maven Central.** Solves the token without merging repositories, but requires a Sonatype account, GPG and verification of the `dev.felipeflohr` namespace. Infrastructure unrelated to the rework; can come after A without changing code.

Also discarded, in earlier discussions:
- **Another language / ODBC / "universal driver".** JDBC is already the universal driver; DBeaver is Java and its connections are JDBC URLs; the libraries are already in Java.
- **Declarative descriptor (YAML) for community databases.** Does not cover conversion of exotic types, which is a requirement.
- **JAR plugin via `ServiceLoader`.** Requires the author to build; Groovy delivers the same power with a single file.
- **Skill / CLI instead of MCP.** The criticisms of MCP are about the context cost of servers with dozens of tools; here there are two. The MCP works in more clients.

## 5. Databases

### 5.1 Official and community

- **Official:** PostgreSQL, Oracle and Firebird **(decided)**. Dialect in compiled Java (modules `dbpeek-postgres`, `dbpeek-oracle`, `dbpeek-firebird`) and JDBC driver bundled in the distribution.
- **Community:** any other database configured in DBeaver, as long as there is a Groovy script that claims it.

### 5.2 Each database's folder

Each connection in DBeaver's `data-sources.json` has `provider` and `driver` (e.g. `postgresql` / `postgres-jdbc`, `oracle` / `oracle_thin`, `mysql` / `mysql8`). The driver id is **not unique on its own**: in DBeaver 26.3 the `generic` provider has drivers named `postgresql` and `oracle`, and also hosts Firebird (`firebird_jaybird`, `firebird_jaybird3`), SQLite, DB2, SQL Server and others. That is why the key is the provider + driver pair.

Everything the user adds for a database lives in a single folder, inside `databases/` in the MCP installation **(decided: single folder with script and drivers)**:

```
databases/
├── mysql/                     ← applies to all drivers of the mysql provider
│   ├── dialect.groovy
│   └── mysql-connector-j.jar
├── mysql/mariaDB/             ← more specific: only the mariaDB driver of the mysql provider
│   └── dialect.groovy
├── generic/sqlite_jdbc/       ← the generic provider always requires the driver subfolder
│   └── dialect.groovy
└── oracle/                    ← only an override of the official driver, no script
    └── ojdbc11.jar
```

- For a `<provider>`/`<driver>` connection, the MCP looks first in `databases/<provider>/<driver>/` and then in `databases/<provider>/` **(design choice)**. The more specific folder wins entirely (script and JARs), with no mixing between the two.
- The `generic` provider does not accept a provider-level folder: it groups unrelated databases, and a script in it would catch all of them.
- Inside the folder, `dialect.groovy` and the JARs are optional, each independent of the other.
- Since the MCP knows which database the folder belongs to before compiling the script, there is no conflict between scripts.

### 5.3 Dialect resolution (per connection)

1. The database folder (5.2) has `dialect.groovy` → uses the script (even if the database is official).
2. Otherwise, the provider/driver pair belongs to an official database → uses the official dialect.
3. Otherwise → the connection is **unavailable**, with the message "no dialect for `<provider>/<driver>`; create `databases/<provider>/dialect.groovy`" (or with the driver subfolder, in the case of `generic`).

There is no automatic fallback to the generic dialect **(decided)**. Reason: in several drivers JDBC's `setReadOnly(true)` is only a hint (the Oracle case), and an unknown database could accept side effects the MCP does not know about. Creating the script is the conscious declaration that that database behaves like the generic one.

The mapping "DBeaver provider/driver pairs → official dialect" is a task for the builder, gathered from DBeaver's `plugin.xml` files. The minimum: `postgresql`/`postgres-jdbc` + `postgresql`/`postgresql`, `oracle`/`oracle_thin`, and for Firebird the dedicated provider `jaybird`/`jaybird` (plugin `org.jkiss.dbeaver.ext.firebird`) + `generic`/`firebird_jaybird` + `generic`/`firebird_jaybird3`. Beware of the homonyms in `generic` (`generic`/`postgresql`, `generic`/`oracle`): by default they do **not** count as official **(design choice)**, since they are not the driver the official dialects test.

### 5.4 JDBC driver resolution (per connection)

| | 1st | 2nd | 3rd |
|---|---|---|---|
| **Official** | JARs in the database folder (5.2) | bundled driver | — |
| **Community** | JARs in the database folder (5.2) | driver files according to DBeaver's `drivers.xml` | connection unavailable, with an error |

- **Official databases always use the bundled driver**, unless the user puts JARs in the database folder **(decided)**. An override on an official database logs a warning ("untested combination").
- Driver and dialect are independent: a script that replaces the official dialect keeps using the bundled driver if the folder has no JARs.
- All JARs in the folder go into that driver's classloader.
- Reading `drivers.xml` and resolving the JAR paths (`${drivers_home}`, `${dbeaver_home}`) already exist in `dbeaver-config` (`DBeaverDriverImpl`).
- **Each driver has its own classloader**, isolated, with all of the driver's files. Two versions of the same driver do not collide.
- The driver class name, for community databases, comes from `drivers.xml`.
- The error message for the 3rd case says which driver was missing and the two ways out: open the connection once in DBeaver (so it downloads the driver) or put the JAR in the database folder.
- Known limitations: `drivers.xml` only lists drivers already downloaded or edited in DBeaver; drivers with `${dbeaver_home}` require knowing where DBeaver is installed (the path is optional in `dbeaver-config`). In both cases the connection falls into the 3rd-case error **(to verify: how to detect the DBeaver installation folder on each system)**.

## 6. Groovy scripts

### 6.1 Where they live

`dialect.groovy` inside the database folder, in `databases/` in the MCP installation (sections 5.2 and 9.1). No other place is read.

### 6.2 Contract

A script is evaluated and must return (as its last expression) an instance of `Dialect` from `dbpeek`. Which database it applies to is given by the folder, not by the script. The MCP provides a base class for scripts:

```groovy
// databases/mysql/mariaDB/dialect.groovy
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

class MariaDbDialect extends GenericDialectScript {}
new MariaDbDialect()
```

- `GenericDialectScript` inherits the behavior of `dbpeek`'s `GenericDialect` (which is a `record` and cannot be extended). The driver class comes from `drivers.xml` (or from the bundled driver, for official databases); the author does not repeat it.
- **The script is compiled with the classloader of that connection's driver**, so it can import and use driver classes directly (e.g. `value instanceof com.mysql.cj.jdbc.Blob`) **(decided, by the choice of a single folder)**. Consequence: a folder's script is compiled once per resolved driver; if generic folders (`databases/mysql/`) serve different drivers, the same script may be compiled more than once.
- The base class offers an overridable method to build the SSH tunnel URL (section 11).
- The author may override any `Dialect` method: `forbiddenFunctions`, `beginReadOnlyTransaction`, `normalizeValue`, `classify`, `accepts` and the forced connection properties (section 10). The authors' guide asks each script to research whether its database's driver has a read-only property and to declare it.
- **Conversion of exotic types is a requirement** **(decided)**: it is the reason for Groovy rather than a descriptor.
- **A script may replace an official dialect entirely, at the user's own risk** **(decided)**. No lock and no option to enable it. The script may, if it wants, obtain the bundled official dialect and delegate to it (e.g. only change `normalizeValue` and keep the list of forbidden functions) **(design choice)**.
- Replacing an official dialect is logged at startup and shows up in the listing as origin `override`.

### 6.3 Errors

- A script that does not compile, throws an exception or does not return a `Dialect`: is ignored, the error goes to the log, and that database's connections appear as unavailable with the reason. The server stays up.
- Scripts are compiled at startup (so that `list_available_connections` already shows compilation errors), after resolving each connection's driver.

### 6.4 Compatibility

The `Dialect` interface of `dbpeek-api` becomes a public API for third parties. Incompatible changes to it break community scripts and must follow SemVer.

## 7. Security (read-only model)

- **`dbpeek`'s four layers stay as they are** **(decided)**: lexical guard (a single command, first token in `SELECT`/`WITH`/`EXPLAIN`/`SHOW`/`VALUES`), syntactic guard (JSqlParser + the dialect's forbidden functions), read-only transaction, rollback/timeout/row limit. They already reject `COMMIT`, `SET TRANSACTION READ WRITE`, data-modifying CTEs, `FOR UPDATE` and multiple commands in the same text.
- **No forbidden-word list.** The lexical guard already covers `DROP` typed as a command; the only extra case (SQL inside a string passed to an unknown function) could be bypassed by concatenation and would generate false positives.
- **No check of the database user's permissions.**
- **Several commands per call arrive as a list**, never as a single `;`-separated text. Each item goes through the guards on its own. (Anthropic's reference Postgres server was broken precisely by accepting `COMMIT; DROP SCHEMA public CASCADE;` in a single text.)
- **Scripts only from the installation folder**, never from the PWD (section 9.1). Scripts and drivers are arbitrary code running with DBeaver's decrypted passwords in memory.
- **The drivers' read-only properties**, forced by the dialect (section 10 and 7.1), reinforce layer 3 of `dbpeek`. They are not a new layer and do not replace the guards.
- The README recommends, prominently, connecting with a database user that only has `SELECT`: it is the only absolute guarantee. It also documents honestly what is not covered (the "What it does not cover" section of `dbpeek` serves as a base) and points dialect authors to the `DialectContractTest` of `dbpeek-testkit`.

### 7.1 Read-only properties of the official drivers

Confirmed on 2026-12-12 by `dbpeek`'s contract tests (`forcedPropertiesKeepTheDatabaseReadOnlyWhenJdbcReadOnlyIsUndone`) against every version of the matrix **(decided, by the tests)**.

- **PostgreSQL (pgjdbc):** `readOnly=true` and `options=-c default_transaction_read_only=on`. The second turns on read-only on the server from the start of the session; a write still fails after `setReadOnly(false)` and `setAutoCommit(true)` on PostgreSQL 15 and on the latest. `readOnlyMode=always` was **discarded**: with autocommit on, pgjdbc answers `setReadOnly(false)` with `SET SESSION CHARACTERISTICS AS TRANSACTION READ WRITE`, which undoes `default_transaction_read_only`. A `SET` from the query is blocked by the guards.
- **Firebird (Jaybird):** **no forced property (discarded after the test)**. Mapping the isolation levels to TPBs with `isc_tpb_read` does not survive `setReadOnly(false)`: Jaybird switches the TPB to write, and the write went through on Firebird 2.5 and on the latest. Read-only stays with `setReadOnly(true)`, which already generates a transaction with `isc_tpb_read`, plus the guards. `GEN_ID` and `NEXT VALUE FOR` are rejected by the syntax guard.
- **Oracle (ojdbc):** no read-only property exists. `setReadOnly(true)` stopped generating a read-only transaction as of the 12c driver; the dialect emits `SET TRANSACTION READ ONLY`. The dialect forces `oracle.net.disableOob=true` for another reason: Oracle 11g cancels a running statement with TCP out-of-band data, which Docker's port forwarding and SSH tunnels drop, so the query timeout never fired; with in-band breaks the cancellation works on 11g and on the latest. `seq.NEXTVAL` advances the sequence even inside a read-only transaction, so the syntax guard rejects that pseudo-column.

## 8. MCP tools

Two tools **(decided)**. Names kept from the current version so as not to break users' habits and prompts **(design choice)**.

### 8.1 `list_available_connections`

- **Does not open a connection to any database** **(decided)**. Only reads local files.
- For each DBeaver connection, from all projects (section 8.3): name, project, database type (provider), driver id, URL, whether it uses SSH, available or not, and, if not, the reason (no dialect, driver not found, script with error).
- Origin of the dialect (`official` / `script`) and of the driver (`built-in` / `DBeaver` / `override`).
- Connections with SSH that used to be filtered out (public key) now appear, since full SSH is supported.

### 8.2 `execute_read_only_query`

Input:
- `connectionName`: name of the connection.
- `statements`: list of SQL commands **(decided: several per call)**.
- `timeoutInSeconds` (optional): time limit for the whole call, connecting included; default 30 seconds, which is also the maximum **(decided by Felipe)**. The limit is configurable (`dbeavermcp.query.timeout-seconds`); the agent may only lower it.
- `maxRows` (optional): default **200** per command **(decided)**; the agent may raise it up to a configurable ceiling **(decided)**. Default ceiling value: 5000 **(design choice)**.

Behavior:
- Each command runs isolated in `dbpeek` (its own read-only transaction and rollback). A command with an error does not prevent the others.
- Each call opens its own connection (and SSH tunnel), runs its commands and closes both before answering, even when a command fails **(decided by Felipe)**. No connection is kept open between calls or reused. Commands still waiting when the time limit runs out are not run and report a `TIMEOUT` error.

Output (per command, in the order received), compact:

```json
{
  "results": [
    { "columns": ["id", "name", "active"],
      "rows": [[1, "Ana", true], [2, "Bruno", false]],
      "truncated": true,
      "rowLimit": 200 },
    { "error": { "kind": "SYNTAX", "message": "...", "rejectedBy": null } }
  ]
}
```

- Columns once, rows as lists **(design choice)**.
- Explicit `truncated` when the limit cut the result.
- Errors classified with `dbpeek`'s `ErrorKind` (via the dialect's `classify`) or, when rejected by a guard, the layer (`GuardLayer`) and the reason.
- Serialization of `dbpeek`'s types (`LocalDate`, `OffsetDateTime`, `byte[]`...) to JSON is left to the builder (suggestion: ISO-8601 for dates and Base64 for binaries).

### 8.3 DBeaver projects

- The MCP reads the connections of **all projects** in the DBeaver workspace, not just `General` **(decided)**. Each project has its own `.dbeaver/` folder with its own `data-sources*.json` and `credentials-config.json`.
- `connectionName` accepts the connection name when it is unique across all projects, and `<project>/<connection>` always (mandatory when the name repeats). The listing shows the qualified name when there is a repetition **(design choice)**.
- Discovering projects: workspace folders with `.dbeaver/`. Projects linked from outside the workspace (DBeaver/Eclipse allows this) are left for the builder to investigate.

## 9. Installation, configuration and distribution

### 9.1 Installation layout

```
dbeaver-mcp/
├── bin/dbeaver-mcp, bin/dbeaver-mcp.bat   ← command configured in the MCP client
├── runtime/                                ← Java generated with jlink
├── app/                                    ← Quarkus application (fast-jar)
└── databases/                              ← one folder per database: dialect.groovy and/or JARs (empty by default; section 5.2)
```

- The `databases/` folder is located **from the installation directory** (where the executable/application is), **never from the PWD** **(design choice, accepted by Felipe)**. The MCP client starts the process from the open project; reading from the PWD would let any repository inject scripts.
- The paths of DBeaver's files (`data-sources.json`, `credentials-config.json`, `drivers.xml`, drivers folder, DBeaver installation folder) remain overridable by command-line argument, as today, with `dbeaver-config`'s per-operating-system defaults.
- Limits (`maxRows` ceiling, call time limit) are also configurable by argument **(design choice)**.

### 9.2 Distribution

- **jlink on all three platforms** **(decided)**: one zip per platform — Windows x64, Linux x64, macOS ARM **(design choice)**.
- **macOS marked as experimental** in the README **(decided)**, with the command `xattr -dr com.apple.quarantine dbeaver-mcp/` documented (Gatekeeper blocks unsigned binaries downloaded through the browser; signing/notarizing requires a paid Apple account and is out of scope).
- **jlink module set (to verify, POC):** community drivers are loaded at runtime and jlink cannot discover the modules they use. The POC compares the size of a runtime with a generous margin (`java.sql`, `java.naming`, `java.management`, `java.security.jgss`, `java.scripting`, cryptography modules, etc.) with a full JRE. If the difference is small, the full set of modules is bundled.
- Release via GitHub Actions in a matrix (Windows, Linux, macOS). Each runner produces its own platform's zip and runs a **smoke test** before publishing: extracts the zip, starts the server through `bin/` as an MCP client would, calls `list_available_connections` with a fake DBeaver configuration and runs a query on a local database (e.g. Postgres installed on the runner). GitHub's macOS runners have no Docker, so the smoke test does not use Testcontainers.
- The release replaces the current scheme (`run.sh`/`run.bat` downloading a JRE on first run).

## 10. Required changes in the libraries

**`dbpeek` (mandatory):**
- The `DriverConnector` loads the driver with `Class.forName(dialect.driverClassName())`, which does not see JARs loaded in a separate classloader. `dbpeek` needs to accept an already-instantiated `Driver` (or a classloader) supplied by the caller. The exact shape of the API is left to the builder, respecting `dbpeek`'s principle that the caller does not turn off guards.
- The `ConnectionSpec` only forwards `user` and `password`. DBeaver connections can have extra driver properties (SSL, Oracle's `internal_logon`, etc.); the `ConnectionSpec` needs to accept additional properties.
- **New `Dialect` method: forced connection properties** **(decided)**. The dialect returns driver properties that are always applied, on top of those coming from DBeaver, so that the driver itself or the database engine enforces read-only, and not only JDBC's `setReadOnly(true)` (which is just a hint). Default: none. The official dialects now declare theirs (section 7.1), and each community script declares those of its database. Example script for SQLite: `open_mode=1` (opens the file read-only at the operating-system level).
- New `dbpeek` release with these changes, following SemVer (the project is at `0.x`).

**`dbeaver-config` (if necessary):** already reads connections, credentials, the SSH authentication type (`PASSWORD`, `PUBLIC_KEY`, `AGENT`), the number of jump servers and `drivers.xml`. Adjustments the builder finds go in as a release of it. Likely ones: reading several projects and several `data-sources*.json` files (section 8.3), SSH key/passphrase data and complete jump servers, detection of the DBeaver installation folder, and the connection's `host`/`port`/`database` fields to rebuild the tunnel URL.

## 11. SSH

- Full support **(decided)**: password; private key with and without passphrase; SSH agent; jump servers (one or more hops).
- Tunnel opened for each call and closed at its end, like the connection (section 8.2); connecting to the SSH servers counts against the call time limit.
- **URL with tunnel** **(design choice)**: the MCP rebuilds the JDBC URL pointing to the tunnel's local port from the connection's `host`/`port`/`database` fields and the driver's URL template in DBeaver (`sampleUrl` of `drivers.xml`/`plugin.xml`), as DBeaver itself does. Connections configured with a manual URL use host/port substitution in the URL. The scripts' base class has an overridable method for formats that neither approach covers. The current function (`JdbcUrlUtils`, a single regex) is not suitable: it fails on Oracle `@host:port:SID` and Firebird `host/port:path`.
- **(to verify)** Which key formats the SSH library accepts (OpenSSH, PEM, PuTTY `.ppk`) and how the SSH agent works on Windows (OpenSSH agent via named pipe, Pageant). The choice of library (the current one uses `com.github.mwiede:jsch`; Apache MINA SSHD is the alternative) is left to the builder, based on this verification.
- A tunnel failure affects only that connection and comes back as an error in the query.
- **SSH library (decided by proof, Plan 4 Task 1)**: `com.github.mwiede:jsch` 2.28.9. Against a test sshd with a Postgres behind it, the same `SELECT 1` through a local forward was run with both libraries:
  - JSch passed password, ed25519 without passphrase, RSA in the new OpenSSH format with passphrase (bcrypt KDF) and RSA in traditional PEM with passphrase, with no dependency besides its own jar (about 300 KB). It rejects PuTTY `.ppk` v3 with passphrase (`kdf Argon2id is not available`) unless BouncyCastle is on the classpath.
  - Apache MINA SSHD 2.20.1 (`sshd-core`) failed ed25519 (it needs an EdDSA provider) and `.ppk` (it needs `sshd-putty`).
  - Agent: JSch reaches `SSH_AUTH_SOCK` through the JDK's Unix domain sockets (Java 16+), the Windows OpenSSH agent pipe can be opened as a file without native code, and Pageant needs JNA. MINA's agent support needs the native Apache Portable Runtime.
  - Jump servers: MINA has `ProxyJump`; with JSch each hop is a session opened through a local forward of the previous one, which is a few lines of code.
  - BouncyCastle is not added (about 8 MB): `.ppk` v3 keys are reported as an unsupported key format with the `puttygen` conversion command.

## 12. Tests

Requirement **(decided)**: automated tests guaranteeing the scenarios below on each official database and version, plus tests with SSH. All run in CI against real databases via Testcontainers (Linux). Nothing is considered supported without passing this matrix.

### 12.1 Database matrix

| Database | Tested versions | Suggested image (the builder confirms) |
|---|---|---|
| Oracle | 11g **and** the latest **(decided)** | `gvenzl/oracle-xe:11` and `gvenzl/oracle-free` (latest) |
| PostgreSQL | the oldest still supported by the community and the latest **(design choice; Felipe did not fix versions)** | `postgres:<version>` |
| Firebird | 2.5 **and** the latest **(decided)** | `jacobalberty/firebird:2.5-ss` and `firebirdsql/firebird` (latest) |

- **A single bundled driver per database must work with the tested versions** **(to verify)**. Known risks: newer Oracle drivers officially support only more recent databases, and the current README promises Oracle 11+; the current project already had to downgrade Jaybird (v5) for Firebird compatibility. If no driver version covers both ends of a database, this goes back to Felipe to decide before proceeding (e.g. a different driver per database version, or raising the minimum version).
- The matrix runs **in both repositories**: in `dbpeek` (dialect contract tests) and in `dbeaver-mcp` (end to end).

### 12.2 Scenarios per database and version

**Read-only guarantee** (in `dbpeek`, via `DialectContractTest`, checking **in the database** that nothing changed):
- Direct DML and DDL (`INSERT`, `UPDATE`, `DELETE`, `MERGE`, `CREATE`, `DROP`, `TRUNCATE`, `GRANT`...).
- Leaving the transaction: `COMMIT`, `ROLLBACK`, `SET TRANSACTION READ WRITE`, `COMMIT; DROP ...` in a single text.
- Data-modifying CTE, `SELECT ... INTO`, `FOR UPDATE`, `EXPLAIN ANALYZE` of a write.
- Functions from each dialect's forbidden list, in quoted, unquoted and qualified forms.
- Sequences/generators (`nextval`, `NEXT VALUE FOR`, `GEN_ID`).
- Cases documented as not covered (autonomous transaction in Oracle, `GEN_ID` inside a function in Firebird): a test that **documents** the real behavior, so that a change in it is noticed.
- Effect of the forced read-only properties (section 7.1): with the properties and with `setReadOnly` forcibly turned off, the write is still rejected.

**Reading** (in `dbeaver-mcp`, end to end):
- Conversion of all relevant column types of each database (numerics, text, dates with and without time zone, binaries, LOBs, booleans, nulls, and specific types such as `INTERVAL`, `JSON`, `XMLTYPE` and Postgres arrays).
- Row limit: default 200, increase by the agent up to the ceiling, correct `truncated`.
- Timeout.
- Several commands in one call, with one of them failing.
- Error classification (syntax, nonexistent object, timeout, rejection by a guard).

### 12.3 SSH

Databases and SSH servers in containers on a shared Docker network, with the database reachable **only** through SSH.

- Authentication: password; key without passphrase; key with passphrase; OpenSSH and PEM formats (and PuTTY `.ppk`, if the library supports it); SSH agent (on Linux, via `ssh-agent`).
- Jump servers: one hop and two hops.
- Tunnel URL for each format: Postgres; Oracle by service and by SID; Firebird with path and with alias. Run against each database in the matrix, at least on the newest version.
- Failures: wrong password, wrong key, SSH server down, tunnel that drops between two queries (reconnection).
- Limitation: the Windows SSH agent (named pipe / Pageant) does not run in a Linux container; it is covered on the Windows runner if feasible, or documented as untested.

### 12.4 Other tests

- Unit and integration tests of the MCP, including the MCP protocol over STDIO (start the server and call the two tools).
- Script loading: valid script, with a compilation error, not returning a `Dialect`, provider folder vs. driver folder, `generic` provider without subfolder, script importing a driver class, override of an official database.
- Reading several projects and names repeated across projects.
- Driver resolution: override, bundled, `drivers.xml`, not found.
- Smoke test of the zip on each platform (section 9.2).

## 13. Project and build

- Rewrite **from scratch, on a new branch**, in the `dbeaver-mcp` repository, replacing the Spring application **(design choice)**. None of the Spring code is reused directly; what it did that was valuable is already in the libraries.
- **Maven**, like the two libraries, instead of the current Gradle **(design choice)**.
- MCP extension: `io.quarkiverse.mcp:quarkus-mcp-server-stdio` (accepts `List<String>` as a tool parameter; redirects the log to stderr).
- **(to verify)** Groovy (`GroovyClassLoader`/`GroovyShell`) running with Quarkus's classloader in JVM mode, and the Groovy version compatible with the chosen Java version.
- The connections do not use Quarkus's datasource (Agroal), which is configured at build time; `dbpeek` opens the connections directly through the driver.

## 14. What is left for the builder

- Exact shape of `dbpeek`'s API changes (section 10).
- Complete mapping of DBeaver provider/driver pairs to the official dialects (minimum in section 5.3).
- Idle/reconnection policy for connections and tunnels.
- JSON serialization of the value types.
- Choice of the SSH library, after the verification.
- Names of the command-line arguments.
- Package structure of the Quarkus project.
- Java version (the current one uses 25; `dbpeek` requires 17+).

## 15. Pending verifications and POCs

1. ~~jlink: module set and size (section 9.2).~~ Done, by the rule in section 9.2: the curated set that `jdeps` finds in the fast-jar, JSch and JNA plus the modules drivers reach by reflection gave a 72 MB runtime; every module of the JDK minus the development tools listed in `distribution/excluded-modules.txt` (javac, jlink, jshell, javadoc, debugger, serviceability tools, internal and incubator modules) gives 75 MB (Windows x64, JDK 25.0.4, `--strip-debug --no-header-files --no-man-pages --compress=zip-6`). The difference is small, so the full set is bundled: it also carries `jdk.crypto.mscapi` (Windows certificate store), `java.sql.rowset`, `java.xml.crypto` and `jdk.management`, which community drivers may need. The scripts compute the list from the building JDK, so per-OS modules come along; `distribution/test/runtime-test.*` checks the image.
2. Groovy + Quarkus classloader (section 13).
3. SSH: key formats and agent on Windows (section 11).
4. Detection of the DBeaver installation folder per system (section 5.4).
5. ~~Real effect of the Postgres and Firebird read-only properties, in the contract tests (section 7.1).~~ Done: see section 7.1.
6. ~~Bundled driver version covering Oracle 11g and the latest, and Firebird 2.5 and the latest (section 12.1).~~ Done: ojdbc11 23.9 covers Oracle 11g XE and Oracle Free (latest); Jaybird 5.0.4 covers Firebird 2.5 and 5.0 (Jaybird 5 does not honor `setQueryTimeout` on 2.5, so `dbpeek` cancels the statement itself).
