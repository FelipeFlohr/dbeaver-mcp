# Plan 5 — Distribution: jlink, per-OS zips, smoke test and release

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver zips that run without Java installed (Windows x64, Linux x64, macOS ARM experimental), with the `databases/` folder, finding everything from the installation folder, verified by a smoke test on each system before the release.

**Architecture:** The Maven build produces Quarkus's fast-jar. One job per system uses that system's JDK 25 `jlink` to produce a lean runtime, assembles the `bin/ runtime/ app/ databases/` tree and packages it into a zip. The launchers set `dbeavermcp.install-dir` from their own location. A minimal single-file Java MCP client (`tools/smoke/SmokeClient.java`) talks to the launcher over STDIO against a PostgreSQL installed on the runner.

**Tech Stack:** JDK 25 (Temurin) with `jlink`/`jdeps`, Quarkus 4.0.2 fast-jar, GitHub Actions (`ubuntu-latest`, `windows-latest`, `macos-latest` ARM), each runner's native PostgreSQL.

**Spec:** `docs/superpowers/specs/2026-12-12-rework-design.md` (sections 9 and 15, item 1).

**Repository:** `dbeaver-mcp`. **Branch:** `rework/distribution`, from `origin/master` after the Plan 3 merge (can run in parallel with Plan 4).

## Global Constraints

- Everything committed to the repositories is in English: code, tests, docs, commit messages.
- No comments in code: no inline comments and no Javadoc in new or changed code.
- Follow Clean Code: small focused classes and methods, intention-revealing names, clean abstractions.
- Always import classes; never use fully-qualified class names inside code.
- Record components go one per line, indented, with `) {}` on its own line (see the format below).
- Every integration test uses Testcontainers (databases, SSH servers, everything that needs a server).
- Exception to the Testcontainers rule: the CI smoke test on the macOS runner uses a natively installed PostgreSQL because GitHub's macOS runners have no Docker; Linux and Windows smoke runs may use either.

```java
public record DBeaverProject(
        String name,
        Path projectPath,
        Path dbeaverPath,
        List<Path> dataSourcesFiles,
        @Nullable Path credentialsFile
) {}
```

- Zip tree, in exactly this shape:
  ```
  dbeaver-mcp/
    bin/dbeaver-mcp        (sh, chmod +x)
    bin/dbeaver-mcp.cmd
    runtime/               (jlink)
    app/                   (contents of target/quarkus-app)
    databases/README.md    (how to add a database; points to the Plan 6 guide)
    LICENSE
    README.md
  ```
- Zip names: `dbeaver-mcp-<version>-windows-x64.zip`, `dbeaver-mcp-<version>-linux-x64.zip`, `dbeaver-mcp-<version>-macos-arm64.zip`.
- Launchers: never depend on the working directory; do not require Java to be installed; forward all arguments; write nothing to stdout before the JVM.
- macOS: experimental; the README (Plan 6) includes `xattr -dr com.apple.quarantine <folder>`.
- The old `scripts/run.sh`/`run.bat` (JRE download) already went away in Plan 3.

## Review Focus

1. **Installation folder with a space or an accent (`C:\Program Files\DBeaver MCP`, `/Users/joão/mcp`).** Expected: the launcher works and `databases/` is found. The smoke test in Task 3 runs from a folder with a space and an accent.
2. **Launcher called through a symbolic link (Linux/macOS) or from another working directory.** Expected: `install-dir` is the zip's real folder. Test in Task 2.
3. **Community driver that needs a JDK module absent from the runtime (e.g. `java.security.jgss` for Kerberos, `java.desktop` because of `java.beans`).** Expected: the runtime includes the module set defined in Task 1, and a real community driver runs in the smoke test. Test in Task 3.
4. **The AI client starts the MCP with a minimal `PATH`/environment.** Expected: the launcher depends on nothing from the `PATH`. Test in Task 3 (`env -i` on Linux/macOS; reduced environment on Windows).
5. **macOS zip in quarantine.** Expected: documented; not testable in CI. Covered in Plan 6.

---

### Task 1: jlink POC — module set

**Files:**
- Create: `distribution/modules.txt` (module list, one per line, with a comment giving the reason)
- Create: `distribution/jlink.sh`, `distribution/jlink.ps1` (`jlink --add-modules $(modules) --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output <dir>`)
- Modify: `docs/superpowers/specs/2026-12-12-rework-design.md` section 15, item 1 (POC result)

- [ ] **Step 1: Collect the modules used by the application**

Run: `jdeps --ignore-missing-deps --multi-release 25 --print-module-deps --recursive --class-path 'dbeaver-mcp/target/quarkus-app/lib/main/*' dbeaver-mcp/target/quarkus-app/quarkus-run.jar`

- [ ] **Step 2: Assemble `modules.txt`** = the output of Step 1 ∪ the modules that JDBC drivers and Groovy tend to use through reflection, beyond what `jdeps` sees: `java.sql`, `java.naming`, `java.management`, `java.security.jgss`, `java.security.sasl`, `java.desktop`, `java.scripting`, `java.xml`, `java.net.http`, `jdk.crypto.ec`, `jdk.crypto.cryptoki`, `jdk.charsets`, `jdk.localedata`, `jdk.zipfs`, `jdk.unsupported`, `jdk.net`, `jdk.naming.dns`, `jdk.security.auth`. Each line with the why.
- [ ] **Step 3: Generate the runtime and run the application with it**

Run: `distribution/jlink.sh target/runtime && target/runtime/bin/java -Ddbeavermcp.install-dir=. -jar dbeaver-mcp/target/quarkus-app/quarkus-run.jar < /dev/null`
Expected: the application starts and exits when stdin is closed, with no `NoClassDefFoundError` or `ClassNotFoundException` on stderr.

- [ ] **Step 4: Record the runtime size and the final list** in section 15 of the design.
- [ ] **Step 5: Commit** — `git commit -am "build: define the jlink module set for the bundled runtime"`

---

### Task 2: Launchers and zip assembly

**Files:**
- Create: `distribution/bin/dbeaver-mcp` (POSIX sh)
- Create: `distribution/bin/dbeaver-mcp.cmd`
- Create: `distribution/databases/README.md`
- Create: `distribution/package.sh`, `distribution/package.ps1` (assembles the tree in `target/dist/dbeaver-mcp/` and produces the zip with the name from the Global Constraints section; arguments: version, system, architecture)
- Create: `distribution/test/launcher-test.sh` (Linux/macOS), `distribution/test/launcher-test.ps1` (Windows)

**Interfaces:**
- `bin/dbeaver-mcp`: resolves its own folder following links (`readlink -f` when it exists; a `readlink` loop on macOS, which lacks `-f` in older versions), `INSTALL_DIR="$(dirname "$BIN_DIR")"`, `exec "$INSTALL_DIR/runtime/bin/java" -Ddbeavermcp.install-dir="$INSTALL_DIR" $DBEAVER_MCP_JAVA_OPTS -jar "$INSTALL_DIR/app/quarkus-run.jar" "$@"`.
- `bin/dbeaver-mcp.cmd`: `@echo off`, `setlocal`, `set "INSTALL_DIR=%~dp0.."`, `"%INSTALL_DIR%\runtime\bin\java.exe" "-Ddbeavermcp.install-dir=%INSTALL_DIR%" %DBEAVER_MCP_JAVA_OPTS% -jar "%INSTALL_DIR%\app\quarkus-run.jar" %*`.
- `DBEAVER_MCP_JAVA_OPTS`: optional variable for JVM options (e.g. `-Xmx`).

- [ ] **Step 1: Write the failing launcher tests** (`launcher-test.*`, with a fake `quarkus-run.jar` that prints `install-dir` and the arguments to stderr):
  - correct `install-dir` when called from another working directory.
  - correct `install-dir` through a symbolic link (Linux/macOS).
  - arguments with spaces pass through intact (`--dbeavermcp.dbeaver.workspace-dir=/tmp/a b`).
  - installation folder with a space and an accent.
  - empty stdout (the launcher prints nothing).
- [ ] **Step 2: Run and watch it fail.** **Step 3: Implement** the launchers and `package.*`. **Step 4: Run and watch it pass** (locally on Windows with `launcher-test.ps1`; Linux through Git Bash does not count — Linux runs in the Task 4 CI).
- [ ] **Step 5: Commit** — `git commit -am "build: add install-dir aware launchers and zip packaging"`

---

### Task 3: STDIO smoke test

**Files:**
- Create: `tools/smoke/SmokeClient.java` (single-file Java, run with `java SmokeClient.java`; JDK only, no dependencies)
- Create: `tools/smoke/README.md`

**Interfaces:**
- `java tools/smoke/SmokeClient.java --install <extracted-zip-folder> --pg-host localhost --pg-port 5432 --pg-user <u> --pg-password <p> --pg-database <db> [--community-jar <path-to-mysql-or-other.jar>]`
- The client:
  1. creates a fake DBeaver workspace in a temporary folder (`General/.dbeaver/data-sources.json` + encrypted `credentials-config.json` — same cipher as Plan 3's `DbeaverWorkspaceFixture`) with a PostgreSQL connection;
  2. if `--community-jar` is given, creates `databases/<provider>/` in the installed folder with the jar and a minimal `dialect.groovy`, and a second connection that uses that driver (the test uses PostgreSQL itself with the `generic`-style driver from another jar — see Step 2);
  3. starts `bin/dbeaver-mcp` (or `.cmd`) with `--dbeavermcp.dbeaver.workspace-dir=<temp>` and a minimal environment (Review Focus 4);
  4. sends `initialize`, `notifications/initialized`, `tools/list`, `tools/call list_available_connections`, `tools/call execute_read_only_query` with `["SELECT 1 AS one", "DELETE FROM pg_class"]`;
  5. verifies: two tools; connection available; first result with `one = 1`; second with `error.kind = REJECTED`; stdout containing only valid JSON-RPC; process exits when stdin is closed within 10 s;
  6. exits with code 0 or 1 and prints the reason.

- [ ] **Step 1: Write the `SmokeClient`.**
- [ ] **Step 2: Community path in the smoke test.** Use the PostgreSQL driver downloaded from Maven Central in a version different from the bundled one, placed in `databases/postgresql/postgres-jdbc/` (proves the override and the driver classloader inside the jlink runtime, Review Focus 3) and, in a second connection with provider `generic` and driver `pg-community`, a `databases/generic/pg-community/` folder with the same jar and a minimal `dialect.groovy`.
- [ ] **Step 3: Run locally on Windows** against a local PostgreSQL (`postgres:latest` container published on 5432) from a folder `C:\Temp\dbeaver mcp ção\` (Review Focus 1).
Expected: `SMOKE OK`.
- [ ] **Step 4: Commit** — `git commit -am "test: add an STDIO smoke test for the packaged distribution"`

---

### Task 4: CI and release workflows

**Files:**
- Modify: `.github/workflows/test.yml` — new `package` job in a matrix (`ubuntu-latest`/linux-x64, `windows-latest`/windows-x64, `macos-latest`/macos-arm64), depends on the tests job; each one: `setup-java` Temurin 25, `./mvnw -B package -DskipTests`, `distribution/jlink.*`, `distribution/package.*`, `launcher-test.*`, installs the runner's native PostgreSQL (a cross-platform Postgres setup action — pick one that is maintained and supports all three systems; no Docker on macOS), extracts the zip into a folder with a space and an accent and runs the `SmokeClient`.
- Replace: `.github/workflows/release.yml` — on a `v*` tag: the same matrix builds and tests the zips; a final job creates the release with `gh release create <tag> <zips> --generate-notes`, marking it as a pre-release when the tag contains `-` (e.g. `v2.0.0-rc.1`). Minimal permissions: `contents: write` only in the release job; `packages: read` to download `dbpeek`/`dbeaver-config`.

- [ ] **Step 1: Write the workflows.**
- [ ] **Step 2: Validate the syntax** — `actionlint` if available (`go run github.com/rhysd/actionlint/cmd/actionlint@latest`), otherwise a manual review.
- [ ] **Step 3: Push the branch and check the `package` job is green on all three systems** — `git push -u origin rework/distribution`; open the PR and follow the CI.
- [ ] **Step 4: If macOS fails because of something system-specific**, record it in the design and mark the macOS job with `continue-on-error: true` (experimental), warning Felipe; Windows and Linux must pass.
- [ ] **Step 5: Commit** — `git commit -am "ci: package, smoke-test and release per-OS distributions"`

The first release (`v2.0.0`) is Felipe's decision, after Plans 3 to 6 are merged.
