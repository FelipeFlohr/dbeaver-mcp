# Plan 2 — dbeaver-config: projects, full connection, full SSH, built-in drivers and DBeaver installation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Expose everything DBeaver MCP needs to read from DBeaver: all projects in the workspace, the connection fields needed to build the JDBC URL, the full SSH data (including jump servers), the driver definitions built into DBeaver's plugins, and the DBeaver installation folder.

**Architecture:** Compatible additions only (release `1.3.0`). New `DBeaverWorkspace` and `DBeaverInstallation` interfaces in the API, with implementations in the core. The existing models gain fields; nothing is removed. Joining credentials with connections remains the responsibility of the consumer (the MCP).

**Tech Stack:** Java 17, Maven (`./mvnw`), Lombok, jspecify, Jackson 3 (`tools.jackson.core:jackson-databind`, `provided` scope) with Jackson 2.22 annotations, StAX, JUnit 5 + junit-pioneer.

**Spec:** `../dbeaver-mcp/docs/superpowers/specs/2026-12-12-rework-design.md` (sections 5.3, 5.4, 8.3, 10, 11).

**Repository:** `C:\Users\felipe\Workspace\Repos\dbeaver-config`. **Branch:** `rework/workspace-ssh-drivers`, created from `origin/master`.

## Global Constraints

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

- Java 17. Binary compatibility with `1.2.x`: no public method, field or constructor removed or changed.
- Repository conventions: `@NullMarked`, Lombok models `@Data @NoArgsConstructor @AllArgsConstructor` with `@JsonIgnoreProperties(ignoreUnknown = true)`, JUnit Jupiter `Assertions` assertions, test names as camelCase sentences without a `test` prefix, `@TempDir` in the core tests.
- Every new model class goes into `dbeaver-config-api/src/main/resources/META-INF/native-image/dev.felipeflohr/dbeaver-config-api/reflect-config.json`; take the opportunity to also register the `data.auth.*` classes, which are missing today.
- XML always read with DTDs and external entities turned off (as `DBeaverDriverImpl` already does).
- Release version at the end: `1.3.0`.
- Real DBeaver 26.3 ids (confirmed in the `plugin.xml` files): PostgreSQL `postgresql`/`postgres-jdbc` and `postgresql`/`postgresql`; Oracle `oracle`/`oracle_thin`; Firebird `jaybird`/`jaybird` (Firebird's provider is `jaybird`, not `generic`).

## Review Focus

1. **Project without `credentials-config.json` or with `save-password: false`.** Expected: the connection is listed without credentials, with no exception. Test in Task 2.
2. **`data-sources.json` plus `data-sources-*.json` in the same project, with connection ids repeated across files or across projects.** Expected: each connection carries its source file and project; nothing is silently overwritten. Test in Task 2.
3. **`APPDATA` environment variable missing on Windows.** Expected: a clear configuration exception, not a `NullPointerException`. Test in Task 1.
4. **`plugin.xml` with drivers declared by reference (`<driver id="mysql3" dataSourceType="mysql"/>`, no `class`).** Expected: it does not overwrite the full definition already read. Test in Task 5.
5. **Jump server without a saved credential or with an authentication type different from the main server's.** Expected: each hop carries its own authentication. Test in Task 4.

---

### Task 1: Workspace and projects

**Files:**
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverWorkspace.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverWorkspaceConfig.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/workspace/DBeaverProject.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverWorkspaceImpl.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/exception/DBeaverWorkspaceDoesNotExistException.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/exception/DBeaverDataDirectoryUnavailableException.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverDirectoryProvider.java` (throws `DBeaverDataDirectoryUnavailableException` when `APPDATA` is missing)
- Test: `dbeaver-config-core/src/test/java/dev/felipeflohr/dbeaverconfig/DBeaverWorkspaceImplTest.java`, `dbeaver-config-api/src/test/java/dev/felipeflohr/dbeaver/data/config/DBeaverWorkspaceConfigTest.java`

**Interfaces:**
- Produces:
  ```java
  public interface DBeaverWorkspace {
      List<DBeaverProject> getProjects(DBeaverWorkspaceConfig config) throws DBeaverConfigException;
      List<DBeaverProject> getProjects() throws DBeaverConfigException;
  }
  public class DBeaverWorkspaceConfig {            // @Data
      private Path workspacePath;
      public DBeaverWorkspaceConfig(Path workspacePath)
      public static DBeaverWorkspaceConfig ofDefault() throws DBeaverConfigException   // <DBeaverData>/workspace6
  }
  public record DBeaverProject(
          String name,
          Path projectPath,
          Path dbeaverPath,
          List<Path> dataSourcesFiles,
          @Nullable Path credentialsFile
  ) {}
  ```
- Rules: project = a direct subfolder of the workspace (except `.metadata`) that contains `.dbeaver/`. `dataSourcesFiles` = `data-sources.json` first, then `data-sources-*.json` in alphabetical order. `credentialsFile` = `.dbeaver/credentials-config.json` if it exists, otherwise `null`. Projects sorted by name, `General` first. Projects linked from outside the workspace are left out (design, section 8.3). Nonexistent workspace → `DBeaverWorkspaceDoesNotExistException`.

- [ ] **Step 1: Create the branch** — `git fetch origin && git switch -c rework/workspace-ssh-drivers origin/master && git branch --unset-upstream`
- [ ] **Step 2: Failing tests** (`DBeaverWorkspaceImplTest`, with `@TempDir` building a fake workspace)
  - `listsEveryProjectWithADbeaverFolder` — `General`, `Clientes`, `zeta`; `.metadata` and a folder without `.dbeaver/` ignored; order `General, Clientes, zeta`.
  - `collectsMainAndExtraDataSourcesFilesInOrder` — `data-sources.json`, `data-sources-b.json`, `data-sources-a.json` → `[data-sources.json, data-sources-a.json, data-sources-b.json]`.
  - `projectWithoutCredentialsHasNullCredentialsFile`
  - `projectWithoutDataSourcesHasEmptyList`
  - `throwsWhenWorkspaceDoesNotExist`
  - `DBeaverWorkspaceConfigTest.throwsClearErrorWhenAppDataIsMissingOnWindows` — `@SetSystemProperty(key="os.name", value="Windows 11")`, `@ClearEnvironmentVariable(key="APPDATA")` → `DBeaverDataDirectoryUnavailableException`.
- [ ] **Step 3: Run and watch it fail** — `./mvnw -B test -Dtest='DBeaverWorkspace*Test'` → FAIL.
- [ ] **Step 4: Implement** according to the rules.
- [ ] **Step 5: Run and watch it pass** — `./mvnw -B verify` → BUILD SUCCESS.
- [ ] **Step 6: Commit** — `git add -A && git commit -m "feat: list every DBeaver project in the workspace"`

---

### Task 2: Full connection (URL fields, properties, origin, saved password)

**Files:**
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfiguration.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnection.java`
- Modify: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverDataSourceImpl.java` (behavior does not change; only the models)
- Modify: `dbeaver-config-core/src/test/resources/data-sources.json` (new cases below)
- Test: `dbeaver-config-core/src/test/java/dev/felipeflohr/dbeaverconfig/DBeaverDataSourceImplTest.java`

**Interfaces:**
- Produces (new fields, DBeaver's JSON names in parentheses):
  - `DBeaverConnectionConfiguration`: `@Nullable String host`, `@Nullable String port` (string, as DBeaver writes it), `@Nullable String database`, `@Nullable String server`, `@Nullable String configurationType` (`"configurationType"`: `MANUAL` or `URL`), `@Nullable String authModel` (`"auth-model"`), `Map<String, String> properties` (`"properties"`, default empty), `Map<String, String> providerProperties` (`"provider-properties"`, default empty).
  - `DBeaverConnection`: `boolean savePassword` (`"save-password"`), `@Nullable String folder`.
  - The `@AllArgsConstructor` constructors change arity; also keep the old constructor, handwritten, for binary compatibility.

- [ ] **Step 1: Failing tests**
  - `readsManualConnectionFields` — `host`, `port` `"5432"`, `database`, `configurationType` `MANUAL`.
  - `readsUrlModeConnection` — `configurationType` `URL`, `url` filled in, `host` null.
  - `readsDriverPropertiesAndProviderProperties` — `properties` `{"ssl":"true"}`; Oracle `providerProperties` `{"@dbeaver-sid-service@":"SID"}`.
  - `readsSavePasswordFlag` — one connection `true`, another `false`.
  - `keepsLegacyConstructorWorking` — `new DBeaverConnectionConfiguration(url, type, handlers)` still compiles and fills the maps as empty.
- [ ] **Step 2: Run and watch it fail** — `./mvnw -B -pl dbeaver-config-core -am test -Dtest=DBeaverDataSourceImplTest` → FAIL.
- [ ] **Step 3: Implement** the fields and the legacy constructor.
- [ ] **Step 4: Run and watch it pass** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: expose host, port, database, configuration type and driver properties of a connection"`

---

### Task 3: Capture the real SSH format with jump servers in DBeaver 26.3

The format of each jump server's properties (`data-sources.json`) and of its credentials (`credentials-config.json`) is not documented and does not appear as a constant in DBeaver's plugins (only `jumpServer.count`). This task generates the real fixtures.

**Files:**
- Create: `dbeaver-config-core/src/test/resources/ssh/data-sources.json`, `ssh/credentials-config.json`
- Create: `dbeaver-config-core/src/test/resources/ssh/README.md` (how the fixtures were generated, DBeaver version)

- [ ] **Step 1: Generate the sample connections in the DBeaver 26.3 installed on Felipe's machine**

DBeaver is in `%LOCALAPPDATA%\DBeaver` and the workspace in `%APPDATA%\DBeaverData\workspace6`. Ask Felipe (or, with his permission, use computer use on the DBeaver window) to create, in a test project called `mcp-fixtures`, with fake hosts (`ssh1.example.test` etc.) and without testing the connection:
1. Postgres with SSH by password, password saved.
2. Postgres with SSH by key without passphrase (`C:\keys\id_ed25519`).
3. Postgres with SSH by key with saved passphrase.
4. Postgres with SSH by agent.
5. Postgres with SSH by password and **two jump servers**: the first by key with passphrase, the second by password.
6. Oracle with SID (`@dbeaver-sid-service@` = SID) and Oracle with service name.
7. Firebird (`jaybird`) with a file path.
8. A connection with "Save password" unchecked.

- [ ] **Step 2: Copy and decrypt**

Copy `workspace6/mcp-fixtures/.dbeaver/data-sources.json` and `credentials-config.json` to `src/test/resources/ssh/`. Decrypt the credentials with `DBeaverCipherImpl` itself in a temporary test, to record in the folder's `README.md` the JSON keys found for the jump servers (e.g. `network/ssh_tunnel/...`). Check that there are no real secrets in the fixtures (only the fake values typed in the previous step).

- [ ] **Step 3: Commit** — `git add dbeaver-config-core/src/test/resources/ssh && git commit -m "test: add DBeaver 26.3 SSH and jump server fixtures"`

---

### Task 4: Full SSH (main + jump servers)

**Files:**
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfigurationSSHTunnelProperties.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfigurationSSHTunnelHandler.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverSSHJumpServer.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/auth/DBeaverAuthConnectionData.java` (jump servers' credentials, at the key discovered in Task 3)
- Test: `dbeaver-config-core/src/test/java/dev/felipeflohr/dbeaverconfig/DBeaverSshFixturesTest.java`

**Interfaces:**
- Produces:
  - `DBeaverConnectionConfigurationSSHTunnelHandler`: `boolean savePassword` (`"save-password"`).
  - `DBeaverConnectionConfigurationSSHTunnelProperties`: `List<DBeaverSSHJumpServer> getJumpServers()` (read from the indexed properties in the format from Task 3, in index order; empty without jump servers), plus `@Nullable String localHost`, `@Nullable Integer localPort`, `@Nullable String remoteHost`, `@Nullable Integer remotePort`, `boolean shareTunnels`.
  - `DBeaverSSHJumpServer`, with `Optional<DBeaverSSHAuthType> authTypeValue()`:
    ```java
    public record DBeaverSSHJumpServer(
            int index,
            String host,
            int port,
            String authType,
            @Nullable String keyPath,
            boolean enabled
    ) {}
    ```
  - `DBeaverAuthConnectionData`: `Map<Integer, DBeaverAuthSSHTunnel> getJumpServerCredentials()` (empty when there are none).
  - If the real format requires a `@JsonAnySetter` for indexed properties, implement it in the properties model; the mapping stays encapsulated there.

- [ ] **Step 1: Failing tests** (against the Task 3 fixtures)
  - `passwordTunnelHasPasswordAuthAndSavedPassword`
  - `keyTunnelWithoutPassphraseHasKeyPathAndNoPassword`
  - `keyTunnelWithPassphraseStoresThePassphraseAsPassword`
  - `agentTunnelHasAgentAuthAndNoSecrets`
  - `jumpServersAreReadInOrderWithTheirOwnAuth` — two hops; the first `PUBLIC_KEY` with `keyPath` and passphrase; the second `PASSWORD`.
  - `connectionWithoutSavedPasswordHasNoCredentials`
  - `tunnelWithoutJumpServersHasEmptyList`
- [ ] **Step 2: Run and watch it fail** — `./mvnw -B -pl dbeaver-config-core -am test -Dtest=DBeaverSshFixturesTest`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run and watch it pass** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: read SSH jump servers and their credentials"`

---

### Task 5: DBeaver installation and drivers built into the plugins

**Files:**
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverInstallation.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverInstallationConfig.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverInstallationImpl.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/BuiltInDriversReader.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/driver/DBeaverDrivers.java` (merge method)
- Create: `dbeaver-config-core/src/test/resources/plugins/` — real `plugin.xml` files (DBeaver's Apache 2.0 license) from the `ext.postgresql`, `ext.oracle`, `ext.firebird`, `ext.mysql`, `ext.generic` plugins, packaged into test jars by the test itself
- Test: `DBeaverInstallationImplTest.java`, `BuiltInDriversReaderTest.java`

**Interfaces:**
- Produces:
  ```java
  public interface DBeaverInstallation {
      Optional<Path> findInstallation(DBeaverInstallationConfig config);   // first candidate that has plugins/org.jkiss.dbeaver.*.jar
      Optional<Path> findInstallation();
      DBeaverDrivers getBuiltInDrivers(Path dbeaverHome) throws DBeaverConfigException;
  }
  public class DBeaverInstallationConfig {   // @Data
      private List<Path> candidates;          // ofDefault(): candidates per system, in the order below
      public static DBeaverInstallationConfig ofDefault()
      public static DBeaverInstallationConfig of(Path explicitHome)   // only the given folder
  }
  // DBeaverDrivers
  public DBeaverDrivers mergedWith(DBeaverDrivers overrides)   // overrides (drivers.xml) wins field by field when non-null; libraries come from the override if it has any
  ```
- Default candidates, in this order: Windows `%LOCALAPPDATA%\DBeaver`, `%ProgramFiles%\DBeaver`, `%ProgramFiles(x86)%\DBeaver`; macOS `/Applications/DBeaver.app/Contents/Eclipse`, `~/Applications/DBeaver.app/Contents/Eclipse`; Linux `/usr/share/dbeaver-ce`, `/usr/share/dbeaver`, `/opt/dbeaver`, `/opt/dbeaver-ce`, `/snap/dbeaver-ce/current/usr/share/dbeaver-ce`, `/var/lib/flatpak/app/io.dbeaver.DBeaverCommunity/current/active/files/dbeaver`, `~/.local/share/flatpak/app/io.dbeaver.DBeaverCommunity/current/active/files/dbeaver`.
- `BuiltInDriversReader`: reads the `plugin.xml` of each `plugins/org.jkiss.dbeaver.ext.*.jar` (and of `plugins/org.jkiss.dbeaver.ext.*/plugin.xml` folders, when the plugin comes unpacked). Provider = the `id` of the `<datasource>` that contains the `<drivers>`; from each `<driver>` it reads `id`, `label` → `name`, `class`, `sampleURL` → `sampleUrl`, `defaultPort` → `port`, `defaultDatabase`, `defaultUser`, `description`. A `<driver>` without `class` (a reference) does not overwrite a definition already read. The plugins' libraries are not read (the downloaded jars come from `drivers.xml`).

- [ ] **Step 1: Failing tests**
  - `findsTheFirstCandidateThatContainsDbeaverPlugins` (`@TempDir` with two candidates, only the second valid)
  - `returnsEmptyWhenNoCandidateIsAnInstallation`
  - `explicitHomeIsTheOnlyCandidate`
  - `readsBuiltInDriversFromPluginJars` — `postgresql/postgres-jdbc` with `org.postgresql.Driver` and `jdbc:postgresql://{host}[:{port}]/[{database}]`; `oracle/oracle_thin`; `jaybird/jaybird` with `jdbc:firebirdsql://{host}:{port}/{file}`; `mysql/mysql8`.
  - `referenceDriverWithoutClassDoesNotOverwriteTheDefinition` — `mysql/mysql3` without `class` does not erase an earlier definition.
  - `drivers.xml overrides built-in fields and supplies jars` (`mergeKeepsBuiltInClassAndTakesJarsFromDriversXml`) — `drivers.xml` with only `<library>`/`<file>` of `postgres-jdbc` → result with the plugin's `class` and the jars from `drivers.xml`.
  - `xxeIsDisabledInPluginXml`
- [ ] **Step 2: Run and watch it fail.**
- [ ] **Step 3: Implement.** `DBeaverDriverConfig` gains `public static DBeaverDriverConfig ofDefault(@Nullable Path dbeaverHome)` so that `${dbeaver_home}` resolves when the installation is found.
- [ ] **Step 4: Run and watch it pass** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: detect the DBeaver installation and read its built-in driver definitions"`

---

### Task 6: Small fixes, README and release 1.3.0

**Files:**
- Modify: `DBeaverDataSourceConfigFileDoesNotExistException` (message says "credentials"; fix to "data sources")
- Modify: `pom.xml` (explicit `maven-compiler-plugin` version and `<maven.compiler.release>17</maven.compiler.release>` instead of source/target)
- Modify: `reflect-config.json` (all the new classes and the `data.auth.*` ones)
- Modify: `README.md` (modules and the `DBeaverWorkspace`, `DBeaverInstallation`, `DBeaverDriver` interfaces)
- Test: `DBeaverDataSourceConfigTest.messageNamesTheDataSourcesFile`

- [ ] **Step 1: Failing message test** → **Step 2: fix it** → **Step 3:** `./mvnw -B verify` → BUILD SUCCESS.
- [ ] **Step 4: Commit and push** — `git commit -am "fix: name the data sources file in its missing-file error" && git push -u origin rework/workspace-ssh-drivers`
- [ ] **Step 5: Open the PR to `master`** with `gh pr create`. **The merge and the `v1.3.0` release are Felipe's** (the workflow publishes when the release is marked as a pre-release). Until then, the following plans use `./mvnw -B install -Drevision=1.3.0 -DskipTests` from this branch.
