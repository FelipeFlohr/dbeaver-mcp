# STDIO smoke test

`SmokeClient.java` checks a packaged DBeaver MCP the way an AI client uses it: it starts the launcher from an unzipped
release, talks JSON-RPC over stdin and stdout, and fails on anything a client would trip over.

It needs only a JDK (25 or newer) and a PostgreSQL server:

```
java tools/smoke/SmokeClient.java --install <unzipped>/dbeaver-mcp --version <version> \
  --pg-host localhost --pg-port 5432 --pg-user <user> --pg-password <password> --pg-database <database> \
  [--community-jar <postgresql-driver.jar>]
```

What it does:

1. Writes a throwaway DBeaver workspace (`General/.dbeaver/data-sources.json` and an encrypted `credentials-config.json`)
   with a PostgreSQL connection.
2. With `--community-jar`, also installs that jar as an override in `databases/postgresql/postgres-jdbc/`, and as a
   community driver with a minimal `dialect.groovy` in `databases/generic/pg-community/`, used by a second connection.
   Use a PostgreSQL driver version different from the bundled one.
3. Starts `bin/dbeaver-mcp` (`bin\dbeaver-mcp.cmd` on Windows) from a temporary working directory, with only the
   variables the MCP SDKs pass to servers by default and no `PATH`, and the workspace as the
   `--dbeavermcp.dbeaver.workspace-dir` argument.
4. Sends `initialize`, `tools/list`, `list_available_connections` and, for each connection,
   `execute_read_only_query` with `SELECT 1 AS one` and `DELETE FROM pg_class`.
5. Checks: the server reports the version given in `--version`; two tools; every connection available (the
   override reported as `OVERRIDE`, the community connection as `SCRIPT`); `one = 1`; the `DELETE` rejected with `error.kind = REJECTED`; every stdout line is JSON-RPC 2.0; the
   process exits within 10 seconds after stdin closes.

It prints `SMOKE OK` and exits with 0, or prints `SMOKE FAILED: <reason>` and exits with 1. The server's stderr is
kept in `stderr.log` inside the temporary folder it reports on failure.
