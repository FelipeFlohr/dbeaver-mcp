# DBeaver MCP

An [MCP (Model Context Protocol)](https://modelcontextprotocol.io/) server that lets AI tools run read-only SQL on the
databases you already configured in [DBeaver](https://dbeaver.io/), using DBeaver's connections, saved credentials,
drivers and SSH tunnels.

Officially supported and tested on every release:

| Database   | Tested versions                          |
|------------|------------------------------------------|
| PostgreSQL | 15 and the latest                        |
| Oracle     | 11g and the latest (Oracle Database Free) |
| Firebird   | 2.5 and the latest (5.0)                 |

Any other database works through a short script you drop next to the server: see [Other databases](#other-databases).

## Security

Read this before pointing an AI tool at a database you care about.

Every statement passes four layers before it returns rows:

1. **Lexical guard.** One statement per item, and it must start with `SELECT`, `WITH`, `EXPLAIN`, `SHOW` or `VALUES`.
2. **Syntax guard.** The statement is parsed, and it is rejected if it writes (including data-modifying `WITH`),
   locks (`FOR UPDATE`), changes the transaction, or calls a function the database's dialect forbids.
3. **Read-only transaction.** The connection runs in a read-only transaction, reinforced by driver settings that make
   the database itself refuse writes where the driver allows it:
   - PostgreSQL: `readOnly=true` and `default_transaction_read_only=on` for the session.
   - Oracle: `SET TRANSACTION READ ONLY` on every statement (the Oracle driver has no read-only setting).
   - Firebird: a read-only transaction (Jaybird has no setting that survives a switch back to read-write).
4. **Rollback, time limit and row limit.** Every statement is rolled back, cancelled when the call runs out of time,
   and cut at the row limit.

Several statements in one call arrive as a list and each one goes through the four layers on its own; text with
several statements separated by `;` is rejected.

What this does **not** cover:

- **A database user with write privileges.** The only absolute guarantee is a user that can only `SELECT`.
  **Connect DBeaver MCP with a database user that has nothing but `SELECT` on what the AI may read.**
- **User-defined functions with side effects.** On Oracle, a function declared `PRAGMA AUTONOMOUS_TRANSACTION` commits
  its own writes even inside a read-only transaction. On Firebird, a function or selectable procedure that calls
  `GEN_ID` advances the generator. No name-based list can recognize them; do not grant `EXECUTE` on such functions.
- **Writes to another database** through `dblink`, `postgres_fdw` or similar, and side-effecting or network functions
  not yet on the dialect's forbidden list. The lists come from research and adversarial tests, not from a proof.
- **Community databases** (see [Other databases](#other-databases)) are protected only by the generic guards, the JDBC
  read-only flag and whatever their script adds. Their scripts and drivers run inside the server, next to DBeaver's
  decrypted passwords: install only scripts and jars you trust.
- **SSH host keys are accepted without checking**, as DBeaver does by default. A machine that can impersonate your SSH
  server could see the traffic.

The server reads scripts and override jars only from its own installation folder, never from the folder the AI tool
runs in.

## Installation

1. Download the zip for your system from the [Releases](https://github.com/FelipeFlohr/dbeaver-mcp/releases) page:
   `dbeaver-mcp-<version>-windows-x64.zip`, `dbeaver-mcp-<version>-linux-x64.zip` or
   `dbeaver-mcp-<version>-macos-arm64.zip`.
2. Extract it anywhere. Java is included; nothing else is needed. The folder looks like this:

   ```
   dbeaver-mcp/
     bin/dbeaver-mcp        the command for Linux and macOS
     bin/dbeaver-mcp.cmd    the command for Windows
     runtime/               the bundled Java runtime
     app/                   the server
     databases/             scripts and drivers for other databases (only a README at first)
     examples/              ready-made scripts for MySQL and SQLite
     README.md, LICENSE
   ```

3. Configure your AI tool with the command in `bin/` (next section).

DBeaver must have the connections you want, with **Save password** enabled for each of them.

**macOS (experimental).** The build is not signed. After extracting, remove the quarantine flag that macOS puts on
downloaded files, or it will refuse to run the bundled Java:

```bash
xattr -dr com.apple.quarantine /path/to/dbeaver-mcp
```

## Configuring your AI tool

The examples use these folders; replace them with yours:

- Linux and macOS: `/opt/dbeaver-mcp`
- Windows: `C:\Program Files\DBeaver MCP` (a path with a space, on purpose)

**On Windows, always start the server through `cmd /c`.** Node-based tools (Claude Code, Claude Desktop, Gemini CLI)
cannot start a `.cmd` file directly. Through `cmd /c`, the path to `dbeaver-mcp.cmd` may contain spaces, but the
options after it may not: set options whose value has a space as environment variables (see [Options](#options)).

### Claude Code

Project scope (stored in the project's `.mcp.json`, shared with your team) or user scope (every project):

```bash
claude mcp add --scope project --transport stdio dbeaver-mcp -- /opt/dbeaver-mcp/bin/dbeaver-mcp
claude mcp add --scope user --transport stdio dbeaver-mcp -- /opt/dbeaver-mcp/bin/dbeaver-mcp
```

Windows (PowerShell or Command Prompt):

```powershell
claude mcp add --scope project --transport stdio dbeaver-mcp -- cmd /c "C:\Program Files\DBeaver MCP\bin\dbeaver-mcp.cmd"
claude mcp add --scope user --transport stdio dbeaver-mcp -- cmd /c "C:\Program Files\DBeaver MCP\bin\dbeaver-mcp.cmd"
```

With an option set through the environment:

```powershell
claude mcp add --scope user --transport stdio dbeaver-mcp -e "DBEAVERMCP_DBEAVER_WORKSPACE_DIR=D:\DBeaver Data\workspace6" -- cmd /c "C:\Program Files\DBeaver MCP\bin\dbeaver-mcp.cmd"
```

### Claude Desktop

Edit `claude_desktop_config.json` (Settings → Developer → Edit Config): `%APPDATA%\Claude\claude_desktop_config.json`
on Windows, `~/Library/Application Support/Claude/claude_desktop_config.json` on macOS. Restart Claude Desktop after
saving.

macOS:

```json
{
  "mcpServers": {
    "dbeaver-mcp": {
      "command": "/opt/dbeaver-mcp/bin/dbeaver-mcp"
    }
  }
}
```

Windows (in JSON every `\` is written `\\`):

```json
{
  "mcpServers": {
    "dbeaver-mcp": {
      "command": "cmd",
      "args": ["/c", "C:\\Program Files\\DBeaver MCP\\bin\\dbeaver-mcp.cmd"]
    }
  }
}
```

### Gemini CLI

Add the server to `~/.gemini/settings.json` (every project) or `.gemini/settings.json` in a project. Linux and macOS:

```json
{
  "mcpServers": {
    "dbeaver-mcp": {
      "command": "/opt/dbeaver-mcp/bin/dbeaver-mcp"
    }
  }
}
```

Windows:

```json
{
  "mcpServers": {
    "dbeaver-mcp": {
      "command": "cmd",
      "args": ["/c", "C:\\Program Files\\DBeaver MCP\\bin\\dbeaver-mcp.cmd"],
      "env": {
        "DBEAVERMCP_DBEAVER_WORKSPACE_DIR": "D:\\DBeaver Data\\workspace6"
      }
    }
  }
}
```

(`env` is optional; it is there to show where options with spaces go.)

### Codex CLI

Add the server to `~/.codex/config.toml`. Linux and macOS:

```toml
[mcp_servers.dbeaver-mcp]
command = "/opt/dbeaver-mcp/bin/dbeaver-mcp"
```

Windows (single quotes keep the backslashes as they are):

```toml
[mcp_servers.dbeaver-mcp]
command = "cmd"
args = ["/c", 'C:\Program Files\DBeaver MCP\bin\dbeaver-mcp.cmd']
```

### Check that it works

Ask the AI tool: *"List my available database connections."* It calls `list_available_connections` and shows every
DBeaver connection, with the reason any of them cannot be used.

## Tools

### `list_available_connections`

Lists every connection of every DBeaver project without connecting to any database. Each connection has:

| Field               | Meaning                                                                                  |
|---------------------|------------------------------------------------------------------------------------------|
| `connectionName`    | The name to pass to `execute_read_only_query` (see [DBeaver projects](#dbeaver-projects)) |
| `project`, `name`   | The DBeaver project and the connection's name in DBeaver                                  |
| `provider`, `driver` | DBeaver's database type and driver ids (used by [other databases](#other-databases))    |
| `url`               | The JDBC URL                                                                              |
| `ssh`, `sshHops`    | Whether the connection uses an SSH tunnel, and through how many servers                   |
| `available`         | Whether it can be queried                                                                 |
| `dialect`           | `OFFICIAL` (PostgreSQL, Oracle, Firebird) or `SCRIPT` (a `dialect.groovy`)                 |
| `driverSource`      | `EMBEDDED` (bundled), `DBEAVER` (downloaded by DBeaver) or `OVERRIDE` (a jar in `databases/`) |
| `unavailableReason`, `detail` | Why it cannot be queried, and the specifics                                     |

What to do for each `unavailableReason`:

| Reason                      | What to do                                                                                     |
|-----------------------------|------------------------------------------------------------------------------------------------|
| `CREDENTIALS_NOT_SAVED`     | Enable **Save password** for the connection in DBeaver.                                         |
| `NO_DIALECT`                | The database is not PostgreSQL, Oracle or Firebird: add a `dialect.groovy` ([Other databases](#other-databases)). |
| `DRIVER_NOT_FOUND`          | Connect once from DBeaver so it downloads the driver, or put the driver jar in the database's folder under `databases/`. |
| `SCRIPT_ERROR`              | The database's `dialect.groovy` does not compile or failed; `detail` has the error.              |
| `URL_UNRESOLVED`            | The JDBC URL could not be built, or could not be pointed at the SSH tunnel. Check host, port and database in DBeaver, or override `tunnelUrl` in the dialect script. |
| `SSH_CREDENTIALS_NOT_SAVED` | Save the SSH password or the key's passphrase in DBeaver's SSH tab.                              |
| `SSH_KEY_NOT_FOUND`         | The private key file set in DBeaver's SSH tab does not exist.                                     |
| `SSH_AGENT_NOT_FOUND`       | The connection uses an SSH agent and none is running (see [SSH](#ssh)).                           |
| `UNEXPECTED_ERROR`          | A bug: please open an issue with `detail`.                                                       |

### `execute_read_only_query`

| Argument           | Meaning                                                                                       |
|--------------------|-----------------------------------------------------------------------------------------------|
| `connectionName`   | A `connectionName` from `list_available_connections`.                                          |
| `statements`       | A list of SQL statements, **one statement per item**, run in order (at most 50).               |
| `timeoutInSeconds` | Optional. Time limit for the whole call, connecting included; default 30, also the maximum.  |
| `maxRows`          | Optional. Rows returned per statement; default 200, at most 5000.                              |

Every call opens its own connection (and SSH tunnel), runs the statements and closes both before answering, even when a
statement fails: nothing stays open between calls. Statements still waiting when the time limit runs out are not run
and report a `TIMEOUT` error. The answer holds one result per statement, in order. A failing statement does not stop
the others:

```json
{
  "results": [
    { "columns": ["id", "name", "active"],
      "rows": [[1, "Ana", true], [2, "Bruno", false]],
      "truncated": true,
      "rowLimit": 2 },
    { "error": { "kind": "REJECTED", "message": "...", "rejectedBy": "SYNTAX" } },
    { "error": { "kind": "UNKNOWN_IDENTIFIER", "message": "relation \"itens\" does not exist" } }
  ]
}
```

- `truncated: true` means the statement had more rows than `rowLimit`. The AI can call again with a larger `maxRows`
  (up to 5000), or narrow the query with `WHERE`, aggregates or its own `LIMIT`/`FETCH FIRST`.
- `error.kind` is `REJECTED` when a guard refused the statement (`rejectedBy` is `LEXICAL` or `SYNTAX`), `CONNECTION`
  when the server could not connect (wrong password, unreachable host, an SSH hop that failed), or what the database
  answered: `UNKNOWN_IDENTIFIER`, `PERMISSION`, `TIMEOUT` or `OTHER`.
- A problem with the request itself (an unknown or unavailable connection, more than 50 statements, `maxRows` outside
  1 to 5000) comes back as a tool error with a message, without `results`.
- Dates and times are ISO-8601 strings; binary values are Base64.
- A value longer than 65536 characters (or bytes, before Base64) is cut to that length, and the statement's result
  carries `truncatedValues` with how many values were cut. The field is absent when nothing was cut.

## Options

Every option is a `--dbeavermcp.<name>=<value>` argument after the command, or an environment variable with the same
name in upper case and `_` for `.` and `-` (`dbeavermcp.query.max-rows-ceiling` → `DBEAVERMCP_QUERY_MAX_ROWS_CEILING`).
On Windows, use the environment variable for any value with a space.

| Option                                  | Default                                        | Meaning                                   |
|-----------------------------------------|------------------------------------------------|-------------------------------------------|
| `dbeavermcp.dbeaver.workspace-dir`      | DBeaver's workspace (below)                    | DBeaver workspace folder                  |
| `dbeavermcp.dbeaver.drivers-file`       | `.metadata/.config/drivers.xml` in the workspace | DBeaver's driver settings                 |
| `dbeavermcp.dbeaver.drivers-home`       | `DBeaverData/drivers`                          | Where DBeaver keeps downloaded drivers    |
| `dbeavermcp.dbeaver.home`               | detected                                       | DBeaver's installation folder             |
| `dbeavermcp.query.default-max-rows`     | `200`                                          | `maxRows` when the AI does not send one   |
| `dbeavermcp.query.max-rows-ceiling`     | `5000`                                         | Largest `maxRows` accepted                |
| `dbeavermcp.query.timeout-seconds`      | `30`                                           | Call time limit; also the largest allowed |
| `dbeavermcp.query.max-statements`       | `50`                                           | Statements accepted per call              |
| `dbeavermcp.query.max-value-length`     | `65536`                                        | Characters (or bytes) kept per value      |
| `dbeavermcp.ssh.connect-timeout-seconds` | `15`                                          | Time to connect to each SSH server        |

DBeaver's workspace is found in its standard place: `%APPDATA%\DBeaverData\workspace6` on Windows,
`~/.local/share/DBeaverData/workspace6` on Linux, `~/Library/DBeaverData/workspace6` on macOS.

The launchers cap the JVM heap at 256 MB (`-Xmx256m`). Other JVM options go in the `DBEAVER_MCP_JAVA_OPTS` environment
variable, which comes after that default and wins over it: `DBEAVER_MCP_JAVA_OPTS=-Xmx512m` raises the cap to 512 MB.

The server writes its log to stderr; most AI tools show it in their MCP logs.

## DBeaver projects

Connections are read from every project in the workspace, not only `General`. When a connection's name is unique,
`connectionName` is that name. When two projects have a connection with the same name, the listing shows
`<project>/<connection>` (for example `Billing/production`), and that is the name to use. If one project has two
connections with the same name, each is listed as `<project>/<connection> [<id>]`, with DBeaver's connection id.

## SSH

Connections that use DBeaver's SSH tunnel work as they do in DBeaver:

- **Password**, and keyboard-interactive login answered with that password.
- **Private key**, with or without a passphrase: OpenSSH (`BEGIN OPENSSH PRIVATE KEY`, including ed25519), PEM
  (`BEGIN RSA/EC PRIVATE KEY`) and PKCS#8 (unencrypted, or RSA/EC encrypted with PBES2). Two formats are not supported,
  and the error shows the command that converts them: PuTTY `.ppk` version 3 with a passphrase (`puttygen`), and
  encrypted PKCS#8 ed25519 or PBES1 keys (`ssh-keygen -p`).
- **SSH agent**: the agent in `SSH_AUTH_SOCK` (Linux, macOS, and Windows when set); on Windows, the
  **OpenSSH Authentication Agent** service and **Pageant**. Load your key into the agent before starting the AI tool.
- **Jump servers**: any number, in the order configured in DBeaver.

Each call opens its own tunnel, listening only on `127.0.0.1`, and closes it before answering. A connection with SSH never falls back to connecting directly: if its URL cannot be pointed at the tunnel,
it is listed as `URL_UNRESOLVED`. SSH failures name the server that failed (`SSH hop 2 (user@host:22): ...`).

## Other databases

Any database with a JDBC driver works with a `dialect.groovy` script in `databases/<provider>/` (or
`databases/<provider>/<driver>/`) inside the installation folder. The script says what is read-only for that
database: functions to forbid, driver settings to force, how to convert values. The driver jar can come from DBeaver or
sit in the same folder. Ready-made MySQL and SQLite scripts come in the zip's `examples/` folder, and the guide is in
[DIALECTS.md](https://github.com/FelipeFlohr/dbeaver-mcp/blob/master/DIALECTS.md).

## Migrating from 0.x

Version 1.0 replaces the Spring Boot server that downloaded a Java runtime on first start.

- **The command changes.** Point your AI tool at `bin/dbeaver-mcp` (Linux, macOS) or `cmd /c ...\bin\dbeaver-mcp.cmd`
  (Windows) instead of `run.sh`/`run.bat`, then delete the old folder. Java now comes inside the zip.
- **The path options change.** `--dbeavermcp.dbeaver.config.data-sources-file-path` and
  `--dbeavermcp.dbeaver.config.credentials-config-file-path` are gone: the server reads every project of the
  workspace, so give the workspace folder with `--dbeavermcp.dbeaver.workspace-dir` if it is not in the standard place
  (DBeaver's `drivers.xml` is then read from that workspace too).
- **The cipher options are gone.** `dbeavermcp.dbeaver.cipher.key` and `dbeavermcp.dbeaver.cipher.iv` were removed:
  credentials are always decrypted with DBeaver's own key.
- **`get_table_columns_from_jpa_entity` is removed.** Only `list_available_connections` and `execute_read_only_query` remain.
- **Those two tool names stay the same**, and so do the arguments `connectionName`, `statements` and `timeoutInSeconds`, so
  prompts keep working; `maxRows` is new. `timeoutInSeconds` now limits the whole call instead of each statement, and
  cannot go above 30 seconds unless `dbeavermcp.query.timeout-seconds` raises it. Results are now compact: columns
  once and rows as lists, with `truncated` when the row limit cut them.
- **SSH key and agent connections, and every DBeaver project**, which 0.x skipped, now appear in the listing.

## Building from source

Requirements: JDK 25. `dbpeek` and `dbeaver-config` come from GitHub Packages, so Maven needs a GitHub token with
`read:packages` in `~/.m2/settings.xml` (servers `github` and `github-dbeaver-config`).

```bash
cd dbeaver-mcp
./mvnw verify
```

The tests start databases and SSH servers with Testcontainers, so Docker must be running. To build a zip for your
system, run `./mvnw package -DskipTests -Dquarkus.application.version=<version>` in `dbeaver-mcp/`, then, from the
repository root, `distribution/package.sh <version> <system> <architecture>` (or `distribution\package.ps1` on Windows);
the zip lands in `target/dist/` at the repository root.

## License

[MIT](LICENSE)
