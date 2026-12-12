# Plano 2 — dbeaver-config: projetos, conexão completa, SSH completo, drivers embutidos e instalação do DBeaver

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Expor tudo o que o DBeaver MCP precisa ler do DBeaver: todos os projetos do workspace, os campos de conexão necessários para montar a URL JDBC, os dados completos de SSH (incluindo jump servers), as definições de driver embutidas nos plugins do DBeaver e a pasta de instalação do DBeaver.

**Architecture:** Só acréscimos compatíveis (release `1.3.0`). Novas interfaces `DBeaverWorkspace` e `DBeaverInstallation` na API, com implementações no core. Os modelos existentes ganham campos; nada é removido. A junção de credenciais com conexões continua sendo responsabilidade de quem consome (o MCP).

**Tech Stack:** Java 17, Maven (`./mvnw`), Lombok, jspecify, Jackson 3 (`tools.jackson.core:jackson-databind`, escopo `provided`) com anotações Jackson 2.22, StAX, JUnit 5 + junit-pioneer.

**Spec:** `../dbeaver-mcp/docs/superpowers/specs/2026-12-12-rework-design.md` (seções 5.3, 5.4, 8.3, 10, 11).

**Repositório:** `C:\Users\felipe\Workspace\Repos\dbeaver-config`. **Branch:** `rework/workspace-ssh-drivers`, criada a partir de `origin/master`.

## Global Constraints

- Java 17. Compatibilidade binária com `1.2.x`: nenhum método, campo ou construtor público removido ou alterado.
- Convenções do repositório: `@NullMarked`, modelos Lombok `@Data @NoArgsConstructor @AllArgsConstructor` com `@JsonIgnoreProperties(ignoreUnknown = true)`, asserções JUnit Jupiter `Assertions`, nomes de teste em frase camelCase sem prefixo `test`, `@TempDir` nos testes do core.
- Toda classe de modelo nova entra em `dbeaver-config-api/src/main/resources/META-INF/native-image/dev.felipeflohr/dbeaver-config-api/reflect-config.json`; aproveitar para registrar também as `data.auth.*`, que hoje faltam.
- XML sempre lido com DTD e entidades externas desligadas (como o `DBeaverDriverImpl` já faz).
- Versão do release ao fim: `1.3.0`.
- Ids reais do DBeaver 26.3 (confirmados nos `plugin.xml`): PostgreSQL `postgresql`/`postgres-jdbc` e `postgresql`/`postgresql`; Oracle `oracle`/`oracle_thin`; Firebird `jaybird`/`jaybird` (o provider do Firebird é `jaybird`, não `generic`).

## Review Focus

1. **Projeto sem `credentials-config.json` ou com `save-password: false`.** O esperado é a conexão ser listada sem credencial, sem exceção. Teste na Tarefa 2.
2. **`data-sources.json` mais `data-sources-*.json` no mesmo projeto, com ids de conexão repetidos entre arquivos ou entre projetos.** O esperado é cada conexão carregar o arquivo e o projeto de origem; nada é sobrescrito silenciosamente. Teste na Tarefa 2.
3. **Variável de ambiente `APPDATA` ausente no Windows.** O esperado é uma exceção de configuração clara, não `NullPointerException`. Teste na Tarefa 1.
4. **`plugin.xml` com drivers declarados por referência (`<driver id="mysql3" dataSourceType="mysql"/>`, sem `class`).** O esperado é não sobrescrever a definição completa já lida. Teste na Tarefa 5.
5. **Jump server sem credencial salva ou com tipo de autenticação diferente do servidor principal.** O esperado é cada salto carregar a própria autenticação. Teste na Tarefa 4.

---

### Task 1: Workspace e projetos

**Files:**
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverWorkspace.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverWorkspaceConfig.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/workspace/DBeaverProject.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverWorkspaceImpl.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/exception/DBeaverWorkspaceDoesNotExistException.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/exception/DBeaverDataDirectoryUnavailableException.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverDirectoryProvider.java` (lança `DBeaverDataDirectoryUnavailableException` quando `APPDATA` falta)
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
  public record DBeaverProject(String name, Path projectPath, Path dbeaverPath,
                               List<Path> dataSourcesFiles, @Nullable Path credentialsFile) {}
  ```
- Regras: projeto = subpasta direta do workspace (exceto `.metadata`) que contém `.dbeaver/`. `dataSourcesFiles` = `data-sources.json` primeiro, depois `data-sources-*.json` em ordem alfabética. `credentialsFile` = `.dbeaver/credentials-config.json` se existir, senão `null`. Projetos ordenados por nome, `General` primeiro. Projetos ligados de fora do workspace ficam fora (desenho, seção 8.3). Workspace inexistente → `DBeaverWorkspaceDoesNotExistException`.

- [ ] **Step 1: Criar a branch** — `git fetch origin && git switch -c rework/workspace-ssh-drivers origin/master && git branch --unset-upstream`
- [ ] **Step 2: Testes que falham** (`DBeaverWorkspaceImplTest`, com `@TempDir` montando um workspace falso)
  - `listsEveryProjectWithADbeaverFolder` — `General`, `Clientes`, `zeta`; `.metadata` e uma pasta sem `.dbeaver/` ignoradas; ordem `General, Clientes, zeta`.
  - `collectsMainAndExtraDataSourcesFilesInOrder` — `data-sources.json`, `data-sources-b.json`, `data-sources-a.json` → `[data-sources.json, data-sources-a.json, data-sources-b.json]`.
  - `projectWithoutCredentialsHasNullCredentialsFile`
  - `projectWithoutDataSourcesHasEmptyList`
  - `throwsWhenWorkspaceDoesNotExist`
  - `DBeaverWorkspaceConfigTest.throwsClearErrorWhenAppDataIsMissingOnWindows` — `@SetSystemProperty(key="os.name", value="Windows 11")`, `@ClearEnvironmentVariable(key="APPDATA")` → `DBeaverDataDirectoryUnavailableException`.
- [ ] **Step 3: Rodar e ver falhar** — `./mvnw -B test -Dtest='DBeaverWorkspace*Test'` → FAIL.
- [ ] **Step 4: Implementar** conforme as regras.
- [ ] **Step 5: Rodar e ver passar** — `./mvnw -B verify` → BUILD SUCCESS.
- [ ] **Step 6: Commit** — `git add -A && git commit -m "feat: list every DBeaver project in the workspace"`

---

### Task 2: Conexão completa (campos de URL, propriedades, origem, senha salva)

**Files:**
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfiguration.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnection.java`
- Modify: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverDataSourceImpl.java` (não muda comportamento; só os modelos)
- Modify: `dbeaver-config-core/src/test/resources/data-sources.json` (casos novos abaixo)
- Test: `dbeaver-config-core/src/test/java/dev/felipeflohr/dbeaverconfig/DBeaverDataSourceImplTest.java`

**Interfaces:**
- Produces (campos novos, nomes JSON do DBeaver entre parênteses):
  - `DBeaverConnectionConfiguration`: `@Nullable String host`, `@Nullable String port` (string, como o DBeaver grava), `@Nullable String database`, `@Nullable String server`, `@Nullable String configurationType` (`"configurationType"`: `MANUAL` ou `URL`), `@Nullable String authModel` (`"auth-model"`), `Map<String, String> properties` (`"properties"`, padrão vazio), `Map<String, String> providerProperties` (`"provider-properties"`, padrão vazio).
  - `DBeaverConnection`: `boolean savePassword` (`"save-password"`), `@Nullable String folder`.
  - Os construtores `@AllArgsConstructor` mudam de aridade; manter também o construtor antigo, escrito à mão, para compatibilidade binária.

- [ ] **Step 1: Testes que falham**
  - `readsManualConnectionFields` — `host`, `port` `"5432"`, `database`, `configurationType` `MANUAL`.
  - `readsUrlModeConnection` — `configurationType` `URL`, `url` preenchida, `host` nulo.
  - `readsDriverPropertiesAndProviderProperties` — `properties` `{"ssl":"true"}`; `providerProperties` Oracle `{"@dbeaver-sid-service@":"SID"}`.
  - `readsSavePasswordFlag` — uma conexão `true`, outra `false`.
  - `keepsLegacyConstructorWorking` — `new DBeaverConnectionConfiguration(url, type, handlers)` ainda compila e preenche os mapas vazios.
- [ ] **Step 2: Rodar e ver falhar** — `./mvnw -B -pl dbeaver-config-core -am test -Dtest=DBeaverDataSourceImplTest` → FAIL.
- [ ] **Step 3: Implementar** os campos e o construtor legado.
- [ ] **Step 4: Rodar e ver passar** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: expose host, port, database, configuration type and driver properties of a connection"`

---

### Task 3: Capturar o formato real de SSH com jump servers no DBeaver 26.3

O formato das propriedades de cada jump server (`data-sources.json`) e das credenciais dele (`credentials-config.json`) não está documentado e não aparece como constante nos plugins do DBeaver (só `jumpServer.count`). Esta tarefa gera as fixtures reais.

**Files:**
- Create: `dbeaver-config-core/src/test/resources/ssh/data-sources.json`, `ssh/credentials-config.json`
- Create: `dbeaver-config-core/src/test/resources/ssh/README.md` (como as fixtures foram geradas, versão do DBeaver)

- [ ] **Step 1: Gerar as conexões de exemplo no DBeaver 26.3 instalado na máquina do Felipe**

O DBeaver está em `%LOCALAPPDATA%\DBeaver` e o workspace em `%APPDATA%\DBeaverData\workspace6`. Pedir ao Felipe (ou, com a permissão dele, usar computer use na janela do DBeaver) para criar num projeto de teste chamado `mcp-fixtures`, com hosts falsos (`ssh1.example.test` etc.) e sem testar a conexão:
1. Postgres com SSH por senha, senha salva.
2. Postgres com SSH por chave sem passphrase (`C:\keys\id_ed25519`).
3. Postgres com SSH por chave com passphrase salva.
4. Postgres com SSH por agente.
5. Postgres com SSH por senha e **dois jump servers**: o primeiro por chave com passphrase, o segundo por senha.
6. Oracle com SID (`@dbeaver-sid-service@` = SID) e Oracle com service name.
7. Firebird (`jaybird`) com caminho de arquivo.
8. Uma conexão com "Save password" desmarcado.

- [ ] **Step 2: Copiar e decifrar**

Copiar `workspace6/mcp-fixtures/.dbeaver/data-sources.json` e `credentials-config.json` para `src/test/resources/ssh/`. Decifrar o credentials com o próprio `DBeaverCipherImpl` num teste temporário para registrar no `README.md` da pasta as chaves JSON encontradas para os jump servers (ex.: `network/ssh_tunnel/...`). Conferir que não há segredo real nas fixtures (só valores falsos digitados no passo anterior).

- [ ] **Step 3: Commit** — `git add dbeaver-config-core/src/test/resources/ssh && git commit -m "test: add DBeaver 26.3 SSH and jump server fixtures"`

---

### Task 4: SSH completo (principal + jump servers)

**Files:**
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfigurationSSHTunnelProperties.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverConnectionConfigurationSSHTunnelHandler.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/datasource/DBeaverSSHJumpServer.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/auth/DBeaverAuthConnectionData.java` (credenciais dos jump servers, na chave descoberta na Tarefa 3)
- Test: `dbeaver-config-core/src/test/java/dev/felipeflohr/dbeaverconfig/DBeaverSshFixturesTest.java`

**Interfaces:**
- Produces:
  - `DBeaverConnectionConfigurationSSHTunnelHandler`: `boolean savePassword` (`"save-password"`).
  - `DBeaverConnectionConfigurationSSHTunnelProperties`: `List<DBeaverSSHJumpServer> getJumpServers()` (lido das propriedades indexadas no formato da Tarefa 3, na ordem do índice; vazio sem jump servers), mais `@Nullable String localHost`, `@Nullable Integer localPort`, `@Nullable String remoteHost`, `@Nullable Integer remotePort`, `boolean shareTunnels`.
  - `public record DBeaverSSHJumpServer(int index, String host, int port, String authType, @Nullable String keyPath, boolean enabled)` com `Optional<DBeaverSSHAuthType> authTypeValue()`.
  - `DBeaverAuthConnectionData`: `Map<Integer, DBeaverAuthSSHTunnel> getJumpServerCredentials()` (vazio quando não há).
  - Se o formato real exigir um `@JsonAnySetter` para propriedades com índice, implementá-lo no modelo de propriedades; o mapeamento fica encapsulado ali.

- [ ] **Step 1: Testes que falham** (contra as fixtures da Tarefa 3)
  - `passwordTunnelHasPasswordAuthAndSavedPassword`
  - `keyTunnelWithoutPassphraseHasKeyPathAndNoPassword`
  - `keyTunnelWithPassphraseStoresThePassphraseAsPassword`
  - `agentTunnelHasAgentAuthAndNoSecrets`
  - `jumpServersAreReadInOrderWithTheirOwnAuth` — dois saltos; o primeiro `PUBLIC_KEY` com `keyPath` e passphrase; o segundo `PASSWORD`.
  - `connectionWithoutSavedPasswordHasNoCredentials`
  - `tunnelWithoutJumpServersHasEmptyList`
- [ ] **Step 2: Rodar e ver falhar** — `./mvnw -B -pl dbeaver-config-core -am test -Dtest=DBeaverSshFixturesTest`.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Rodar e ver passar** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: read SSH jump servers and their credentials"`

---

### Task 5: Instalação do DBeaver e drivers embutidos nos plugins

**Files:**
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverInstallation.java`
- Create: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/config/DBeaverInstallationConfig.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/DBeaverInstallationImpl.java`
- Create: `dbeaver-config-core/src/main/java/dev/felipeflohr/dbeaverconfig/BuiltInDriversReader.java`
- Modify: `dbeaver-config-api/src/main/java/dev/felipeflohr/dbeaverconfig/data/driver/DBeaverDrivers.java` (método de mescla)
- Create: `dbeaver-config-core/src/test/resources/plugins/` — `plugin.xml` reais (licença Apache 2.0 do DBeaver) dos plugins `ext.postgresql`, `ext.oracle`, `ext.firebird`, `ext.mysql`, `ext.generic`, empacotados em jars de teste pelo próprio teste
- Test: `DBeaverInstallationImplTest.java`, `BuiltInDriversReaderTest.java`

**Interfaces:**
- Produces:
  ```java
  public interface DBeaverInstallation {
      Optional<Path> findInstallation(DBeaverInstallationConfig config);   // primeira candidata que tem plugins/org.jkiss.dbeaver.*.jar
      Optional<Path> findInstallation();
      DBeaverDrivers getBuiltInDrivers(Path dbeaverHome) throws DBeaverConfigException;
  }
  public class DBeaverInstallationConfig {   // @Data
      private List<Path> candidates;          // ofDefault(): candidatas por sistema, na ordem abaixo
      public static DBeaverInstallationConfig ofDefault()
      public static DBeaverInstallationConfig of(Path explicitHome)   // só a pasta indicada
  }
  // DBeaverDrivers
  public DBeaverDrivers mergedWith(DBeaverDrivers overrides)   // overrides (drivers.xml) vence campo a campo quando não nulo; bibliotecas vêm do override se ele tiver alguma
  ```
- Candidatas padrão, nesta ordem: Windows `%LOCALAPPDATA%\DBeaver`, `%ProgramFiles%\DBeaver`, `%ProgramFiles(x86)%\DBeaver`; macOS `/Applications/DBeaver.app/Contents/Eclipse`, `~/Applications/DBeaver.app/Contents/Eclipse`; Linux `/usr/share/dbeaver-ce`, `/usr/share/dbeaver`, `/opt/dbeaver`, `/opt/dbeaver-ce`, `/snap/dbeaver-ce/current/usr/share/dbeaver-ce`, `/var/lib/flatpak/app/io.dbeaver.DBeaverCommunity/current/active/files/dbeaver`, `~/.local/share/flatpak/app/io.dbeaver.DBeaverCommunity/current/active/files/dbeaver`.
- `BuiltInDriversReader`: lê `plugin.xml` de cada `plugins/org.jkiss.dbeaver.ext.*.jar` (e de pastas `plugins/org.jkiss.dbeaver.ext.*/plugin.xml`, quando o plugin vier descompactado). Provider = `id` do `<datasource>` que contém o `<drivers>`; de cada `<driver>` lê `id`, `label` → `name`, `class`, `sampleURL` → `sampleUrl`, `defaultPort` → `port`, `defaultDatabase`, `defaultUser`, `description`. Um `<driver>` sem `class` (referência) não sobrescreve uma definição já lida. Bibliotecas dos plugins não são lidas (os jars baixados vêm do `drivers.xml`).

- [ ] **Step 1: Testes que falham**
  - `findsTheFirstCandidateThatContainsDbeaverPlugins` (`@TempDir` com duas candidatas, só a segunda válida)
  - `returnsEmptyWhenNoCandidateIsAnInstallation`
  - `explicitHomeIsTheOnlyCandidate`
  - `readsBuiltInDriversFromPluginJars` — `postgresql/postgres-jdbc` com `org.postgresql.Driver` e `jdbc:postgresql://{host}[:{port}]/[{database}]`; `oracle/oracle_thin`; `jaybird/jaybird` com `jdbc:firebirdsql://{host}:{port}/{file}`; `mysql/mysql8`.
  - `referenceDriverWithoutClassDoesNotOverwriteTheDefinition` — `mysql/mysql3` sem `class` não apaga uma definição anterior.
  - `drivers.xml overrides built-in fields and supplies jars` (`mergeKeepsBuiltInClassAndTakesJarsFromDriversXml`) — `drivers.xml` só com `<library>`/`<file>` de `postgres-jdbc` → resultado com `class` do plugin e jars do `drivers.xml`.
  - `xxeIsDisabledInPluginXml`
- [ ] **Step 2: Rodar e ver falhar.**
- [ ] **Step 3: Implementar.** `DBeaverDriverConfig` ganha `public static DBeaverDriverConfig ofDefault(@Nullable Path dbeaverHome)` para que `${dbeaver_home}` resolva quando a instalação for encontrada.
- [ ] **Step 4: Rodar e ver passar** — `./mvnw -B verify`.
- [ ] **Step 5: Commit** — `git commit -am "feat: detect the DBeaver installation and read its built-in driver definitions"`

---

### Task 6: Correções pequenas, README e release 1.3.0

**Files:**
- Modify: `DBeaverDataSourceConfigFileDoesNotExistException` (mensagem diz "credentials"; corrigir para "data sources")
- Modify: `pom.xml` (versão explícita do `maven-compiler-plugin` e `<maven.compiler.release>17</maven.compiler.release>` no lugar de source/target)
- Modify: `reflect-config.json` (todas as classes novas e as `data.auth.*`)
- Modify: `README.md` (módulos e as interfaces `DBeaverWorkspace`, `DBeaverInstallation`, `DBeaverDriver`)
- Test: `DBeaverDataSourceConfigTest.messageNamesTheDataSourcesFile`

- [ ] **Step 1: Teste da mensagem, falhando** → **Step 2: corrigir** → **Step 3:** `./mvnw -B verify` → BUILD SUCCESS.
- [ ] **Step 4: Commit e push** — `git commit -am "fix: name the data sources file in its missing-file error" && git push -u origin rework/workspace-ssh-drivers`
- [ ] **Step 5: Abrir o PR para `master`** com `gh pr create`. **O merge e o release `v1.3.0` são do Felipe** (o workflow publica ao marcar a release como pre-release). Até lá, os planos seguintes usam `./mvnw -B install -Drevision=1.3.0 -DskipTests` a partir desta branch.
